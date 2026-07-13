import { createClient } from '@supabase/supabase-js'

const supabaseUrl = 'https://zqjwrlwadsciivvsysym.supabase.co'
const supabaseAnonKey = 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InpxandybHdhZHNjaWl2dnN5c3ltIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODM1NDcwNzIsImV4cCI6MjA5OTEyMzA3Mn0.twrABoWvakDVZN1oGO77Y7Kej5MWL-Ws9V8QClHK4Wg'

export const supabase = createClient(supabaseUrl, supabaseAnonKey)