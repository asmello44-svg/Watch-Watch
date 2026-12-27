package com.watchwatcher.app.ui.edit

import kotlinx.coroutines.CancellationException
import android.util.Log
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.watchwatcher.app.data.snap.rows
import com.watchwatcher.app.data.snap.WatchCardReader
import com.watchwatcher.app.data.snap.PhotoTextProblem
import com.watchwatcher.app.data.snap.CardDetails
import com.watchwatcher.app.data.db.DocumentKind
import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.collection.Provenance
import com.watchwatcher.app.data.collection.CalendarDates
import com.watchwatcher.app.data.catalog.SearchNormalizer
import android.text.format.DateFormat
import android.net.Uri
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.catalog.CatalogWatchDto
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import com.watchwatcher.app.data.specs.Manufacturers
import com.watchwatcher.app.data.specs.StructuredDataExtractor
import com.watchwatcher.app.di.AppContainer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditForm(
    val brand: String = "",
    val model: String = "",
    val reference: String = "",
    val nickname: String = "",
    val status: OwnershipStatus = OwnershipStatus.OWNED,
    val purchasePrice: String = "",
    val purchaseDate: Long? = null,
    val purchasedFrom: String = "",
    val purchaseChannel: String = "",
    val soldPrice: String = "",
    val serialNumber: String = "",
    val condition: String = "",
    val hasBox: Boolean = false,
    val hasPapers: Boolean = false,
    val papersDate: Long? = null,
    val certifications: Set<String> = emptySet(),
    val extras: Set<String> = emptySet(),
    val lastServiceDate: Long? = null,
    val serviceIntervalYears: String = "5",
    val warrantyUntil: Long? = null,
    val notes: String = "",
    val imageUri: String? = null,
)

/** What came of a photo of the watch's card, receipt or caseback. */
data class SnapState(
    val reading: Boolean = false,
    /** The fields it filled in, in words. */
    val filled: List<String> = emptyList(),
    /** The watches it could be, when the card fits several. */
    val options: List<CatalogWatchEntity> = emptyList(),
    val photo: Uri? = null,
    val kind: DocumentKind = DocumentKind.OTHER,
    val keepPhoto: Boolean = true,
    val problem: String? = null,
)

data class EditUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val form: EditForm = EditForm(),
    val showErrors: Boolean = false,
    /** The user's shops and preferred dealer, offered as quick picks for "Bought from". */
    val trustedShops: Set<String> = emptySet(),
    val preferredDealer: String = "",
    val snap: SnapState = SnapState(),
) {
    val valid: Boolean get() = form.brand.isNotBlank() && form.model.isNotBlank()
}

class EditItemViewModel(
    private val c: AppContainer,
    private val itemId: Long,
    private val catalogId: String?,
    wishlist: Boolean,
    prefill: String,
) : ViewModel() {

    private val _state = MutableStateFlow(EditUiState())
    val state: StateFlow<EditUiState> = _state
    private val _saved = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val saved: SharedFlow<Long> = _saved
    private var existing: CollectionItemEntity? = null
    /** The watch in the database that a photo turned out to be. */
    private var recognised: CatalogWatchEntity? = null

    init {
        viewModelScope.launch {
            val form = when {
                itemId > 0 -> c.collection.get(itemId)?.also { existing = it }?.toForm()
                catalogId != null -> c.catalog.get(catalogId)?.let {
                    EditForm(brand = it.brand, model = it.model, reference = it.reference, imageUri = it.imageUrl)
                }
                prefill.isNotBlank() -> splitName(prefill)
                else -> null
            } ?: EditForm()
            val settings = c.settings.settings.first()
            _state.value = EditUiState(
                loading = false,
                isNew = existing == null,
                form = if (existing == null && wishlist) form.copy(status = OwnershipStatus.WISHLIST) else form,
                trustedShops = settings.trustedSellers,
                preferredDealer = settings.dealer,
            )
        }
    }

    private fun splitName(text: String): EditForm {
        val words = text.trim().split(Regex("\\s+"))
        for (n in 3 downTo 1) {
            if (words.size > n) {
                val brand = words.take(n).joinToString(" ")
                Manufacturers.forBrand(brand)?.let { m ->
                    return EditForm(brand = m.brand, model = words.drop(n).joinToString(" "))
                }
            }
        }
        return EditForm(model = text.trim())
    }

    fun update(transform: (EditForm) -> EditForm) = _state.update { it.copy(form = transform(it.form)) }

    private fun snap(transform: (SnapState) -> SnapState) = _state.update { it.copy(snap = transform(it.snap)) }
    fun keepPhoto(keep: Boolean) = snap { it.copy(keepPhoto = keep) }
    fun photoProblem(message: String) = snap { it.copy(reading = false, problem = message) }

    /** Reads a photo and fills in what's still empty; what the user typed is never replaced. */
    fun readPhoto(context: Context, photo: Uri) = viewModelScope.launch {
        _state.first { !it.loading }
        snap { SnapState(reading = true, keepPhoto = it.keepPhoto) }
        try {
            val lines = c.photoText.read(context, photo)
            val monthFirst = DateFormat.getDateFormatOrder(context).firstOrNull() == 'M'
            val found = withContext(Dispatchers.Default) { WatchCardReader(c.catalog.references(), monthFirst).read(rows(lines)) }
            val options = found.matches.take(MAX_OPTIONS).mapNotNull { c.catalog.get(it.id) }
            snap {
                it.copy(
                    reading = false,
                    photo = photo,
                    kind = when { found.isReceipt -> DocumentKind.RECEIPT; found.isPapers -> DocumentKind.WARRANTY; else -> DocumentKind.OTHER },
                    problem = if (found.isEmpty) "Couldn't find a reference, serial number or date there. Try again in good light, with the card flat and filling the picture." else null,
                )
            }
            fill(found, options)
        } catch (e: PhotoTextProblem) {
            photoProblem(e.message.orEmpty())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("WatchWatcher", "Couldn't read a photo", e)
            photoProblem("Couldn't read that photo. Try another one, or fill the form in by hand.")
        }
    }

    private fun fill(found: CardDetails, options: List<CatalogWatchEntity>) {
        val before = _state.value.form
        val named = before.brand.isNotBlank() || before.model.isNotBlank()
        val sameBrand = !named || found.brand.isEmpty() || SearchNormalizer.normalize(found.brand) == SearchNormalizer.normalize(before.brand)
        val date = found.date?.let(CalendarDates::millisOf)
        update { f ->
            f.copy(
                brand = f.brand.ifBlank { found.brand },
                reference = f.reference.ifBlank { if (sameBrand) found.reference else "" },
                model = f.model.ifBlank { options.map { it.model }.distinct().singleOrNull().orEmpty() },
                serialNumber = f.serialNumber.ifBlank { found.serial },
                purchaseDate = f.purchaseDate ?: date,
                purchasedFrom = f.purchasedFrom.ifBlank { found.dealer },
                purchaseChannel = f.purchaseChannel.ifBlank { if (f.purchasedFrom.isBlank()) Provenance.channelFor(found.dealer).orEmpty() else "" },
                hasPapers = f.hasPapers || found.isPapers,
                papersDate = f.papersDate ?: date.takeIf { found.isPapers },
            )
        }
        if (!named) options.singleOrNull()?.let(::recognise)
        val after = _state.value.form
        snap {
            it.copy(
                options = if (named || options.size < 2) emptyList() else options,
                filled = listOfNotNull(
                    "the watch".takeIf { recognised != null && after.model != before.model } ?: "brand".takeIf { after.brand != before.brand },
                    "reference".takeIf { after.reference != before.reference },
                    "serial number".takeIf { after.serialNumber != before.serialNumber },
                    "date".takeIf { after.purchaseDate != before.purchaseDate || after.papersDate != before.papersDate },
                    "dealer".takeIf { after.purchasedFrom != before.purchasedFrom },
                ),
                problem = it.problem ?: "That matches what's already filled in.".takeIf { _ -> after == before },
            )
        }
    }

    /** The user says which of the watches that fit the card it is. */
    fun pick(watch: CatalogWatchEntity) {
        recognise(watch)
        snap { it.copy(options = emptyList(), filled = listOf("the watch") + (it.filled - setOf("brand", "the watch"))) }
    }

    private fun recognise(watch: CatalogWatchEntity) {
        recognised = watch
        update { it.copy(brand = watch.brand, model = watch.model, reference = watch.reference, imageUri = it.imageUri ?: watch.imageUrl) }
    }

    fun save() = viewModelScope.launch {
        val s = _state.value
        if (!s.valid) {
            _state.update { it.copy(showErrors = true) }
            return@launch
        }
        val f = s.form
        var linkedCatalog = existing?.catalogId ?: catalogId
            // The watch the photo showed, unless the user has since made it another one.
            ?: recognised?.takeIf { it.brand == f.brand.trim() && it.model == f.model.trim() && it.reference == f.reference.trim() }?.id
        if (linkedCatalog == null) {
            linkedCatalog = c.catalog.addCustom(CatalogWatchDto(brand = f.brand.trim(), model = f.model.trim(), reference = f.reference.trim()))
        }
        if (f.imageUri.isNullOrBlank()) c.lookUpPicture(linkedCatalog)
        val base = existing ?: CollectionItemEntity(brand = f.brand, model = f.model)
        val entity = base.copy(
            catalogId = linkedCatalog,
            brand = f.brand.trim(),
            model = f.model.trim(),
            reference = f.reference.trim(),
            nickname = f.nickname.trim().ifBlank { null },
            status = f.status,
            purchasePrice = StructuredDataExtractor.parsePrice(f.purchasePrice),
            purchaseDate = f.purchaseDate,
            purchasedFrom = f.purchasedFrom.trim().ifBlank { null },
            purchaseChannel = f.purchaseChannel.ifBlank { null },
            soldPrice = StructuredDataExtractor.parsePrice(f.soldPrice),
            serialNumber = f.serialNumber.trim().ifBlank { null },
            condition = f.condition.ifBlank { null },
            hasBox = f.hasBox,
            hasPapers = f.hasPapers,
            papersDate = f.papersDate.takeIf { f.hasPapers },
            certifications = f.certifications.toList(),
            extras = f.extras.toList(),
            lastServiceDate = f.lastServiceDate,
            serviceIntervalYears = f.serviceIntervalYears.toIntOrNull(),
            warrantyUntil = f.warrantyUntil,
            notes = f.notes.trim().ifBlank { null },
            imageUri = f.imageUri,
        )
        val id = c.collection.save(entity)
        if (entity.status == OwnershipStatus.WISHLIST && existing?.status != OwnershipStatus.WISHLIST) c.trackWanted(id)
        s.snap.photo?.takeIf { s.snap.keepPhoto && entity.status != OwnershipStatus.WISHLIST }?.let { c.documents.add(id, s.snap.kind, it) }
        withContext(Dispatchers.IO) { c.snaps.deleteRecursively() }
        _saved.emit(id)
    }

    private companion object {
        const val MAX_OPTIONS = 8
    }

    private fun CollectionItemEntity.toForm() = EditForm(
        brand = brand,
        model = model,
        reference = reference,
        nickname = nickname.orEmpty(),
        status = status,
        purchasePrice = purchasePrice?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty(),
        purchaseDate = purchaseDate,
        purchasedFrom = purchasedFrom.orEmpty(),
        purchaseChannel = purchaseChannel.orEmpty(),
        soldPrice = soldPrice?.toLong()?.toString().orEmpty(),
        serialNumber = serialNumber.orEmpty(),
        condition = condition.orEmpty(),
        hasBox = hasBox,
        hasPapers = hasPapers,
        papersDate = papersDate,
        certifications = certifications.toSet(),
        extras = extras.toSet(),
        lastServiceDate = lastServiceDate,
        serviceIntervalYears = serviceIntervalYears?.toString().orEmpty(),
        warrantyUntil = warrantyUntil,
        notes = notes.orEmpty(),
        imageUri = imageUri,
    )
}
