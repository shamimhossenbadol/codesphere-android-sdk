package com.codesphere.sdk.ui

import com.codesphere.sdk.launch.FieldType
import org.junit.Assert.assertEquals
import org.junit.Test

class FieldIconTest {
    private fun icon(key: String, type: FieldType = FieldType.TEXT) = fieldIcon(key, type)

    @Test
    fun `the icon follows the type and then the words of the key`() {
        assertEquals(R.drawable.cs_ic_phone, icon("name", FieldType.PHONE))
        assertEquals(R.drawable.cs_ic_calendar, icon("birthday", FieldType.DATE))
        assertEquals(R.drawable.cs_ic_user, icon("full_name"))
        assertEquals(R.drawable.cs_ic_user, icon("gender", FieldType.CHOICE))
        assertEquals(R.drawable.cs_ic_pin, icon("home_district", FieldType.CHOICE))
        assertEquals(R.drawable.cs_ic_list, icon("blood_group", FieldType.CHOICE))
        assertEquals(R.drawable.cs_ic_edit, icon("tournament"))
    }
}
