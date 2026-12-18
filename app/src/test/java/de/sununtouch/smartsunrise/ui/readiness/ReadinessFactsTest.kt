package de.sununtouch.smartsunrise.ui.readiness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessFactsTest {

    private val allGood = ReadinessFacts(
        notificationsAllowed = true,
        exactAlarmsAllowed = true,
        fullScreenAllowed = true,
        batteryUnrestricted = true,
    )

    @Test
    fun `no issues when everything is allowed`() {
        assertTrue(allGood.issues().isEmpty())
    }

    @Test
    fun `every missing fact is reported with required issues first`() {
        val facts = ReadinessFacts(
            notificationsAllowed = false,
            exactAlarmsAllowed = false,
            fullScreenAllowed = false,
            batteryUnrestricted = false,
        )

        assertEquals(
            listOf(
                ReadinessIssue.NOTIFICATIONS_BLOCKED,
                ReadinessIssue.EXACT_ALARMS_BLOCKED,
                ReadinessIssue.FULL_SCREEN_BLOCKED,
                ReadinessIssue.BATTERY_RESTRICTED,
            ),
            facts.issues(),
        )
    }

    @Test
    fun `blocked vendor autostart is a required issue`() {
        val issues = allGood.copy(autostartAllowed = false).issues()

        assertEquals(listOf(ReadinessIssue.AUTOSTART_BLOCKED), issues)
        assertTrue(issues.single().isRequired)
    }

    @Test
    fun `blocked notifications are a required issue`() {
        val issues = allGood.copy(notificationsAllowed = false).issues()

        assertEquals(listOf(ReadinessIssue.NOTIFICATIONS_BLOCKED), issues)
        assertTrue(issues.single().isRequired)
    }

    @Test
    fun `setup steps keep the done ones and leave out what the device cannot have`() {
        val facts = allGood.copy(exactAlarmsAllowed = false, batteryUnrestricted = false)
        val applicable = setOf(
            ReadinessIssue.NOTIFICATIONS_BLOCKED,
            ReadinessIssue.EXACT_ALARMS_BLOCKED,
            ReadinessIssue.BATTERY_RESTRICTED,
        )

        assertEquals(
            listOf(
                SetupStep(SetupStepKind.NOTIFICATIONS, isDone = true),
                SetupStep(SetupStepKind.EXACT_ALARMS, isDone = false),
                SetupStep(SetupStepKind.BATTERY, isDone = false),
            ),
            facts.setupSteps(applicable, vendorHintDismissed = null),
        )
    }

    @Test
    fun `the vendor hint is a step only on a device with vendor settings`() {
        val applicable = setOf(ReadinessIssue.NOTIFICATIONS_BLOCKED)

        assertEquals(
            listOf(
                SetupStep(SetupStepKind.NOTIFICATIONS, isDone = true),
                SetupStep(SetupStepKind.VENDOR_SETTINGS, isDone = false),
            ),
            allGood.setupSteps(applicable, vendorHintDismissed = false),
        )
        assertEquals(
            SetupStep(SetupStepKind.VENDOR_SETTINGS, isDone = true),
            allGood.setupSteps(applicable, vendorHintDismissed = true).last(),
        )
    }

    @Test
    fun `every step but the vendor hint names the issue it resolves`() {
        SetupStepKind.entries.filter { it != SetupStepKind.VENDOR_SETTINGS }.forEach { kind ->
            val issue = requireNotNull(kind.issue) { "$kind" }
            assertEquals(kind, allGood.setupSteps(setOf(issue), null).single().kind)
        }
        assertEquals(null, SetupStepKind.VENDOR_SETTINGS.issue)
    }
}
