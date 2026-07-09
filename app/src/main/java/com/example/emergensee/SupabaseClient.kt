package com.example.emergensee

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.functions.Functions

object SupabaseClientProvider {

    private const val SUPABASE_URL = "https://zqjwrlwadsciivvsysym.supabase.co"
    private const val SUPABASE_ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InpxandybHdhZHNjaWl2dnN5c3ltIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODM1NDcwNzIsImV4cCI6MjA5OTEyMzA3Mn0.twrABoWvakDVZN1oGO77Y7Kej5MWL-Ws9V8QClHK4Wg"

    val client = createSupabaseClient(
        supabaseUrl = SUPABASE_URL,
        supabaseKey = SUPABASE_ANON_KEY
    ) {
        install(Auth)
        install(Postgrest)
        install(Realtime)
        install(Storage)
        install(Functions)
    }
}