package com.watchwatcher.app.ui.edit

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

data class EditUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val form: EditForm = EditForm(),
    val showErrors: Boolean = false,
    /** The user's shops and preferred dealer, offered as quick picks for "Bought from". */
    val trustedShops: Set<String> = emptySet(),
    val preferredDealer: String = "",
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

    fun save() = viewModelScope.launch {
        val s = _state.value
        if (!s.valid) {
            _state.update { it.copy(showErrors = true) }
            return@launch
        }
        val f = s.form
        var linkedCatalog = existing?.catalogId ?: catalogId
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
        _saved.emit(id)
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
