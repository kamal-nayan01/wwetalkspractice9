package com.nayan.wweanswer

import android.graphics.Bitmap
import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class AnswerResult(val answer: String, val question: String = "", val pages: List<String> = emptyList())

object GeminiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val jsonType = "application/json".toMediaType()

    fun answer(
        provider: String,
        apiKey: String,
        model: String,
        baseUrl: String,
        format: String,
        bitmap: Bitmap,
        search: Boolean,
        wiki: Boolean
    ): AnswerResult {
        if (apiKey.isBlank()) return AnswerResult("UNSURE")
        if (blank(bitmap)) return AnswerResult("UNSURE", "Screen capture is blocked close other screen sharing apps")
        val image = Base64.encodeToString(jpeg(bitmap), Base64.NO_WRAP)
        val prompt = systemPrompt(format) +
            " Read the latest WWE trivia question in the image. " +
            "Return one JSON object only: {\"answer\":\"...\",\"question\":\"...\"}. " +
            "If unsure answer UNSURE. The answer must have no punctuation."
        val raw = when (provider.uppercase()) {
            "OPENAI", "CUSTOM" -> openAi(apiKey, model, baseUrl, prompt, image)
            "ANTHROPIC" -> anthropic(apiKey, model, baseUrl, prompt, image)
            else -> gemini(apiKey, model, prompt, image, search)
        }
        var result = parse(raw)
        if (wiki && result.question.isNotBlank() && result.answer != "UNSURE") {
            val pages = wikiTitles(result.question)
            val evidence = wikiText(pages)
            if (pages.isNotEmpty() && evidence.isNotBlank()) {
                val verifyPrompt = systemPrompt(format) +
                    "\nQuestion: ${result.question}\nWikipedia evidence:\n$evidence\n" +
                    "Answer only from the evidence. " +
                    "Return {\"answer\":\"...\",\"question\":\"...\"}. Use UNSURE if uncertain."
                val verification = when (provider.uppercase()) {
                    "OPENAI", "CUSTOM" -> openAiText(apiKey, model, baseUrl, verifyPrompt)
                    "ANTHROPIC" -> anthropicText(apiKey, model, baseUrl, verifyPrompt)
                    else -> geminiText(apiKey, model, verifyPrompt)
                }
                val checked = parse(verification)
                if (checked.answer != "UNSURE") result = checked
                return AnswerResult(clean(result.answer, format), result.question, pages)
            }
        }
        return AnswerResult(clean(result.answer, format), result.question)
    }

    fun testConnection(provider: String, apiKey: String, model: String, baseUrl: String): String {
        if (apiKey.isBlank()) return "Add an API key"
        return try {
            val raw = when (provider.uppercase()) {
                "OPENAI", "CUSTOM" -> openAiText(apiKey, model, baseUrl, "Reply with OK")
                "ANTHROPIC" -> anthropicText(apiKey, model, baseUrl, "Reply with OK")
                else -> geminiText(apiKey, model, "Reply with OK")
            }
            if (raw.isBlank()) "No response" else "Connected"
        } catch (t: Throwable) {
            "Failed: " + friendlyError(t)
        }
    }

    private fun systemPrompt(format: String): String {
        val rule = when (format.uppercase()) {
            "ABC", "REVERSE_CAPS" -> "Write every answer in ALL CAPITAL letters"
            "BOLD_CAPS", "REVERSE_CAPS_BOLD" -> "Write every answer in bold ALL CAPITAL letters"
            "abc", "BOLD_SMALL" -> "Write every answer in all small letters"
            "REVERSE" -> "Reverse every letter of the answer"
            "REVERSE_SMALL_BOLD" -> "Reverse every letter and write it in bold lowercase"
            "REVERSE_CAPS_BOLD" -> "Reverse every letter and write it in bold ALL CAPS"
            "NO_SPACE" -> "Remove every space from the answer"
            else -> "Write the answer clearly"
        }
        return "You are a WWE trivia expert for questions from 1985 to 2026. " +
            "$rule. Preserve exact names and spelling. No explanation."
    }

    private fun gemini(key: String, model: String, prompt: String, image: String, search: Boolean): String {
        val parts = JSONArray()
            .put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", "image/jpeg").put("data", image)))
        val body = JSONObject()
            .put("generationConfig", JSONObject().put("temperature", 0.0).put("maxOutputTokens", 500))
            .put("contents", JSONArray().put(JSONObject()
                .put("role", "user").put("parts", parts)))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent")
            .addHeader("x-goog-api-key", key)
            .post(body.toString().toRequestBody(jsonType))
            .build()
        return execute(request)
    }

    private fun geminiText(key: String, model: String, prompt: String): String {
        val body = JSONObject()
            .put("generationConfig", JSONObject().put("temperature", 0.0).put("maxOutputTokens", 500))
            .put("contents", JSONArray().put(JSONObject()
                .put("role", "user").put("parts", JSONArray()
                    .put(JSONObject().put("text", prompt)))))
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent")
            .addHeader("x-goog-api-key", key)
            .post(body.toString().toRequestBody(jsonType))
            .build()
        return execute(request)
    }

    private fun openAi(
        key: String,
        model: String,
        baseUrl: String,
        prompt: String,
        image: String
    ): String {
        val content = JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(JSONObject().put("type", "image_url").put("image_url",
                JSONObject().put("url", "data:image/jpeg;base64,$image")))
        val body = JSONObject()
            .put("model", model.trim())
            .put("temperature", 0.0)
            .put("messages", JSONArray().put(JSONObject()
                .put("role", "user").put("content", content)))
        val request = Request.Builder()
            .url(openAiUrl(baseUrl))
            .addHeader("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        return execute(request)
    }

    private fun openAiText(key: String, model: String, baseUrl: String, prompt: String): String =
        execute(Request.Builder()
            .url(openAiUrl(baseUrl))
            .addHeader("Authorization", "Bearer $key")
            .post(JSONObject()
                .put("model", model.trim())
                .put("temperature", 0.0)
                .put("messages", JSONArray().put(JSONObject()
                    .put("role", "user").put("content", prompt)))
                .toString().toRequestBody(jsonType))
            .build())

    private fun openAiUrl(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.openai.com/v1" }
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    private fun anthropic(
        key: String,
        model: String,
        baseUrl: String,
        prompt: String,
        image: String
    ): String {
        val content = JSONArray()
            .put(JSONObject().put("type", "image").put("source", JSONObject()
                .put("type", "base64").put("media_type", "image/jpeg").put("data", image)))
            .put(JSONObject().put("type", "text").put("text", prompt))
        val body = JSONObject()
            .put("model", model.trim())
            .put("max_tokens", 500)
            .put("temperature", 0.0)
            .put("messages", JSONArray().put(JSONObject()
                .put("role", "user").put("content", content)))
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.anthropic.com/v1" }
        val request = Request.Builder()
            .url(if (base.endsWith("/messages")) base else "$base/messages")
            .addHeader("x-api-key", key)
            .addHeader("anthropic-version", "2023-06-01")
            .post(body.toString().toRequestBody(jsonType))
            .build()
        return execute(request)
    }

    private fun anthropicText(key: String, model: String, baseUrl: String, prompt: String): String =
        execute(Request.Builder()
            .url(anthropicUrl(baseUrl))
            .addHeader("x-api-key", key)
            .addHeader("anthropic-version", "2023-06-01")
            .post(JSONObject()
                .put("model", model.trim())
                .put("max_tokens", 500)
                .put("temperature", 0.0)
                .put("messages", JSONArray().put(JSONObject()
                    .put("role", "user").put("content", JSONArray()
                        .put(JSONObject().put("type", "text").put("text", prompt)))))
                .toString().toRequestBody(jsonType))
            .build())

    private fun anthropicUrl(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.anthropic.com/v1" }
        return if (base.endsWith("/messages")) base else "$base/messages"
    }

    private fun execute(request: Request): String {
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw ApiException(response.code)
            return extract(body)
        }
    }

    private fun extract(body: String): String {
        val json = JSONObject(body)
        json.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
            ?.let { if (it.isNotBlank()) return it }
        json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            ?.let { if (it.isNotBlank()) return it }
        json.optJSONArray("content")?.let { content ->
            val text = StringBuilder()
            for (i in 0 until content.length()) {
                val item = content.optJSONObject(i)
                if (item?.optString("type") == "text") text.append(item.optString("text"))
            }
            if (text.isNotEmpty()) return text.toString()
        }
        return body
    }

    private fun parse(raw: String): AnswerResult {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start >= 0 && end > start) {
            try {
                val json = JSONObject(raw.substring(start, end + 1))
                return AnswerResult(
                    json.optString("answer", "UNSURE").trim().ifBlank { "UNSURE" },
                    json.optString("question", "").trim()
                )
            } catch (_: Throwable) {}
        }
        val answer = raw.trim().replace(Regex("[\\n\\r]+"), " ")
        return if (answer.length in 1..80) AnswerResult(answer) else AnswerResult("UNSURE")
    }

    fun clean(raw: String, format: String): String {
        var answer = raw.trim()
        answer = answer.replace(Regex("[\\p{P}\\p{S}]"), "")
            .replace(Regex("\\s+"), " ").trim()
        if (answer.equals("UNSURE", ignoreCase = true)) return "UNSURE"
        return when (format.uppercase()) {
            "ABC", "REVERSE_CAPS" -> answer.reversed().takeIf {
                format.uppercase() == "REVERSE_CAPS"
            }?.uppercase() ?: answer.uppercase()
            "BOLD_CAPS" -> "*${answer.uppercase()}*"
            "abc", "BOLD_SMALL" ->
                if (format.uppercase() == "BOLD_SMALL") "*${answer.lowercase()}*"
                else answer.lowercase()
            "REVERSE" -> answer.reversed().lowercase()
            "REVERSE_SMALL_BOLD" -> "*${answer.reversed().lowercase()}*"
            "REVERSE_CAPS_BOLD" -> "*${answer.reversed().uppercase()}*"
            "NO_SPACE" -> answer.replace(" ", "")
            else -> answer
        }
    }

    private fun jpeg(bitmap: Bitmap): ByteArray {
        val width = 800
        val height = (bitmap.height * width.toFloat() / bitmap.width).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val top = (scaled.height * 0.16f).toInt()
        val cropped = Bitmap.createBitmap(scaled, 0, top, scaled.width,
            (scaled.height - top).coerceAtLeast(1))
        val bytes = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.JPEG, 65, bytes)
        if (scaled !== bitmap) scaled.recycle()
        if (cropped !== scaled) cropped.recycle()
        return bytes.toByteArray()
    }

    private fun blank(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 40).coerceAtLeast(1)
        val stepY = (bitmap.height / 40).coerceAtLeast(1)
        var dark = 0
        var transparent = 0
        var samples = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val alpha = (pixel ushr 24) and 255
                val red = (pixel shr 16) and 255
                val green = (pixel shr 8) and 255
                val blue = pixel and 255
                val brightness = (red + green + blue) / 3
                if (alpha < 20) transparent++
                if (brightness < 18) dark++
                samples++
                x += stepX
            }
            y += stepY
        }
        return samples > 0 && (dark.toFloat() / samples > 0.88f ||
            transparent.toFloat() / samples > 0.88f)
    }

    private fun wikiTitles(question: String): List<String> {
        val url = "https://en.wikipedia.org/w/api.php?action=query&list=search" +
            "&srsearch=" + URLEncoder.encode(question, "UTF-8") +
            "&format=json&srlimit=2"
        return try {
            http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val search = JSONObject(response.body?.string().orEmpty())
                    .optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
                (0 until search.length()).mapNotNull {
                    search.optJSONObject(it)?.optString("title")?.takeIf(String::isNotBlank)
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun wikiText(pages: List<String>): String {
        val output = StringBuilder()
        for (page in pages) {
            val url = "https://en.wikipedia.org/w/api.php?action=parse" +
                "&page=" + URLEncoder.encode(page, "UTF-8") +
                "&prop=wikitext&format=json"
            try {
                http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val text = JSONObject(response.body?.string().orEmpty())
                        .optJSONObject("parse")?.optJSONObject("wikitext")
                        ?.optString("*").orEmpty()
                    output.append(page).append('\n').append(text.take(60000)).append('\n')
                }
            } catch (_: Throwable) {}
            if (output.length >= 90000) break
        }
        return output.toString().take(90000)
    }

    private fun friendlyError(error: Throwable): String =
        if (error is ApiException) when (error.code) {
            429 -> "Quota reached or rate limited"
            503 -> "AI service overloaded"
            401, 403 -> "API key or access denied"
            404 -> "Model not found"
            else -> "HTTP ${error.code}"
        } else error.message?.take(80).orEmpty().ifBlank { "Network error" }

    private class ApiException(val code: Int) : Exception("HTTP $code")
}
