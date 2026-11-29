package com.opendictate.app.scenario

import org.junit.After
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A scenario test: each test gets a phone with the app set up and the accessibility service on. */
@RunWith(RobolectricTestRunner::class)
internal abstract class PhoneScenario {
    protected val phone = ScenarioPhone()

    @After fun turnOff() = phone.close()

    protected fun awaitText(field: FakeField, expected: String) =
        phone.await("\"$expected\" in the field") { field.value == expected }
}
