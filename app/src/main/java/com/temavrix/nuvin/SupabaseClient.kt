package com.temavrix.nuvin

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage

object SupabaseClient {

    const val PROJECT_URL = "https://yoursupabase.supabase.co"
    private const val SUPABASE_KEY = "sb_yoursupabase_b"

    val client = createSupabaseClient(
        supabaseUrl = PROJECT_URL,
        supabaseKey = SUPABASE_KEY
    ) {
        install(Postgrest)
        install(Storage)
    }
}