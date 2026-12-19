package de.sununtouch.smartsunrise.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class InstallSourceTest {
    @Test
    fun knownStoresAreRecognised() {
        assertEquals(InstallSource.F_DROID, installSourceOf("org.fdroid.fdroid"))
        assertEquals(InstallSource.F_DROID, installSourceOf("com.looker.droidify"))
        assertEquals(InstallSource.PLAY, installSourceOf("com.android.vending"))
        assertEquals(InstallSource.OBTAINIUM, installSourceOf("dev.imranr.obtainium"))
        assertEquals(InstallSource.OBTAINIUM, installSourceOf("dev.imranr.obtainium.fdroid"))
    }

    @Test
    fun everythingElseCountsAsInstalledByHand() {
        assertEquals(InstallSource.BY_HAND, installSourceOf(null))
        assertEquals(InstallSource.BY_HAND, installSourceOf("com.google.android.packageinstaller"))
        assertEquals(InstallSource.BY_HAND, installSourceOf("com.android.chrome"))
    }
}
