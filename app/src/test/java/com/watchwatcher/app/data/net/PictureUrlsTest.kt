package com.watchwatcher.app.data.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PictureUrlsTest {

    @Test
    fun `shopify pictures ask for a scaled copy and keep their version`() {
        assertEquals(
            "https://cdn.shopify.com/s/files/1/1996/5921/files/R_3120.jpg?v=1793303264&width=600",
            PictureUrls.sized("https://cdn.shopify.com/s/files/1/1996/5921/files/R_3120.jpg?v=1793303264", 600),
        )
        // A width already there is replaced, not repeated.
        assertEquals(
            "https://www.example-shop.com/cdn/shop/files/watch.png?width=1200",
            PictureUrls.sized("https://www.example-shop.com/cdn/shop/files/watch.png?width=300", 1200),
        )
    }

    @Test
    fun `seiko media library and wix pictures fit within a box`() {
        assertEquals(
            "https://www.grand-seiko.com/us-en/-/media/Images/SBGA493G.png?mw=600&mh=600",
            PictureUrls.sized("https://www.grand-seiko.com/us-en/-/media/Images/SBGA493G.png", 600),
        )
        assertEquals(
            "https://static.wixstatic.com/media/0820ab_032d~mv2.png/v1/fit/w_600,h_600,al_c/0820ab_032d~mv2.png",
            PictureUrls.sized("https://static.wixstatic.com/media/0820ab_032d~mv2.png", 600),
        )
    }

    @Test
    fun `other servers and your own photos are left alone`() {
        val nomos = "https://cdn.nomos-glashuette.com/img/f=scale-down,w=2560,sf=png/webshop/0164.jpg"
        assertEquals(nomos, PictureUrls.sized(nomos, 600))
        val ap = "https://dynamicmedia.audemarspiguet.com/is/image/audemarspiguet/watch-936?size=716,0&fmt=png-alpha&dpr=off"
        assertEquals(ap, PictureUrls.sized(ap, 600))
        // Already resized Wix pictures keep their own size.
        val wix = "https://static.wixstatic.com/media/a~mv2.png/v1/fill/w_300,h_300/a.png"
        assertEquals(wix, PictureUrls.sized(wix, 600))
        assertEquals("content://media/external/images/7", PictureUrls.sized("content://media/external/images/7", 600))
        assertNull(PictureUrls.sized(null, 600))
    }
}
