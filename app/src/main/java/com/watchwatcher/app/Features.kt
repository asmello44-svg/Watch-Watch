package com.watchwatcher.app

/** Parts of the app that some builds leave out. */
object Features {
    /**
     * Sign in with Google and the Drive backup. Left out of the Play Store build until the app's
     * Google Cloud project is published for everyone (until then only listed test users can sign in,
     * for a week at a time). Collections are still kept on the phone and in Android's own backup.
     */
    val googleSignIn: Boolean get() = BuildConfig.GOOGLE_SIGN_IN

    /** Said wherever the app names its sources: brands and shops own their names and pictures. */
    const val INDEPENDENCE_NOTE =
        "Watch-Watcher is independent and isn't affiliated with, or endorsed by, any watch brand, shop or publication. " +
            "Brand names, product photos, prices, reviews and news belong to their owners."
}
