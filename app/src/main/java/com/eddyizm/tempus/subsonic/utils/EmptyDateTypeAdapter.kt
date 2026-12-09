package com.eddyizm.tempus.subsonic.utils

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import java.lang.reflect.Type
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// This adapter handles Date objects, returning null if the JSON string is empty or unparsable.
class EmptyDateTypeAdapter : JsonDeserializer<Date> {

    // Define the date formats expected from the Subsonic server.
    private val dateFormats: List<SimpleDateFormat> = listOf(
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") },
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") },
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    )

    @Throws(JsonParseException::class)
    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Date? {
        val jsonString = try {
            json.asString.trim()
        } catch (e: Exception) {
            return null
        }

        if (jsonString.isEmpty()) {
            return null
        }

        // SimpleDateFormat.parse throws StringIndexOutOfBoundsException (not
        // ParseException) on truncated/numeric dates like "1690000000000"; that
        // used to escape and fail the whole response (e.g. Library -> Albums).
        for (format in dateFormats) {
            try {
                return format.parse(jsonString)
            } catch (e: Exception) {
                // Ignore and try the next format
            }
        }

        return null
    }
}