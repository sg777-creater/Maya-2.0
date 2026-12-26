package com.example

import com.example.data.supabase.SupabaseConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class SupabaseConfigTest {

    @Test
    fun `normalizeUrl strips quotes whitespace and trailing slash`() {
        assertEquals(
            "https://nzmaqvykbxbdlpldueop.supabase.co",
            SupabaseConfig.normalizeUrl("  \"https://nzmaqvykbxbdlpldueop.supabase.co/\"  "),
        )
    }

    @Test
    fun `normalizeKey strips surrounding single or double quotes`() {
        assertEquals("test_key_value", SupabaseConfig.normalizeKey(" 'test_key_value' "))
        assertEquals("test_key_value", SupabaseConfig.normalizeKey("\"test_key_value\""))
    }
}
