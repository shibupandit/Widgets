package app.dotwidgets

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** The service said no: wrong key, missing access, unknown site. */
class Refused(m: String) : Exception(m)

object Net {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)

    fun call(url: String, auth: String? = null, body: String? = null, type: String = "application/json", timeout: Int = 20_000): Pair<Int, String> {
        val h = URL(url).openConnection() as HttpURLConnection
        try {
            h.connectTimeout = 15_000; h.readTimeout = timeout; h.setRequestProperty("User-Agent", "DotWidgets/1.0"); h.setRequestProperty("Accept", "application/json, */*")
            auth?.let { h.setRequestProperty("Authorization", it) }
            if (body != null) { h.requestMethod = "POST"; h.doOutput = true; h.setRequestProperty("Content-Type", type); h.outputStream.use { it.write(body.toByteArray()) } }
            val code = h.responseCode
            return code to ((if (code < 400) h.inputStream else h.errorStream)?.use { String(it.readBytes()) } ?: "")
        } finally { h.disconnect() }
    }

    private fun json(url: String, auth: String? = null, body: String? = null, type: String = "application/json", timeout: Int = 20_000): JSONObject {
        val (code, text) = call(url, auth, body, type, timeout)
        if (code == 429 || code >= 500) throw IOException("$code")
        if (code >= 400) throw Refused("$code " + text.take(200))
        return JSONObject(text)
    }

    /** Looks a place up by name. Null when nothing matches. */
    fun findCity(name: String): Triple<String, Double, Double>? = json("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + enc(name)).optJSONArray("results")?.optJSONObject(0)
        ?.let { Triple(it.getString("name"), it.getDouble("latitude"), it.getDouble("longitude")) }

    private fun siteUp(url: String): Boolean {
        fun once() = runCatching { val h = URL(url).openConnection() as HttpURLConnection
            try { h.connectTimeout = 15_000; h.readTimeout = 20_000; h.setRequestProperty("User-Agent", "DotWidgets/1.0"); h.responseCode < 500 && h.responseCode != 404 } finally { h.disconnect() } }.getOrDefault(false)
        if (once()) return true
        // Is it the site, or this phone's connection? Only the first counts as an outage.
        val online = runCatching { call("https://www.google.com/generate_204").first == 204 }.getOrDefault(false)
        if (!online) throw IOException("phone offline")
        Thread.sleep(3000); return once()
    }

    /** Signs in with a Google service account and returns a short-lived token. */
    private fun google(keyJson: String): String {
        val k = JSONObject(keyJson); val now = System.currentTimeMillis() / 1000; val uri = "https://oauth2.googleapis.com/token"
        val head = b64("""{"alg":"RS256","typ":"JWT"}""".toByteArray()) + "." + b64(JSONObject().put("iss", k.getString("client_email"))
            .put("scope", "https://www.googleapis.com/auth/webmasters.readonly https://www.googleapis.com/auth/analytics.readonly").put("aud", uri).put("iat", now).put("exp", now + 3600).toString().toByteArray())
        val der = Base64.decode(k.getString("private_key").replace(Regex("-----[A-Z ]+-----"), "").replace(Regex("\\s"), ""), Base64.DEFAULT)
        val sig = Signature.getInstance("SHA256withRSA").apply { initSign(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))); update(head.toByteArray()) }.sign()
        return "Bearer " + json(uri, body = "grant_type=" + enc("urn:ietf:params:oauth:grant-type:jwt-bearer") + "&assertion=$head." + b64(sig), type = "application/x-www-form-urlencoded").getString("access_token")
    }

    private fun search(s: Store): JSONObject {
        val auth = google(s.secret("google")); val end = LocalDate.now(); val base = "https://searchconsole.googleapis.com/webmasters/v3/sites/"
        fun ask(prop: String, dim: String, from: LocalDate, rows: Int) = json(base + enc(prop) + "/searchAnalytics/query", auth,
            JSONObject().put("startDate", "$from").put("endDate", "$end").put("dimensions", JSONArray(listOf(dim))).put("rowLimit", rows).toString())
        val u = URL(s.str("site")); val options = listOf("sc-domain:${s.host}", "${u.protocol}://${u.host}/")
        val prop = options.firstOrNull { p -> try { ask(p, "date", end.minusDays(2), 1); true } catch (e: Refused) { false } } ?: throw Refused("no access to this site")
        return Parse.search(ask(prop, "date", end.minusDays(28), 40), ask(prop, "query", end.minusDays(28), 3), end)
    }

    private fun domain(host: String): JSONObject {
        var name = host
        while (name.contains('.')) {
            val (code, text) = call("https://rdap.org/domain/$name")
            if (code == 200) return Parse.rdap(name, JSONObject(text)) ?: throw Refused("no expiry date published")
            if (code == 429 || code >= 500) throw IOException("$code")
            name = name.substringAfter('.')
        }
        throw Refused("not found")
    }

    private fun fetch(s: Store, src: Source): JSONObject = when (src) {
        Source.WEATHER -> Parse.openMeteo(s.str("city"), json("https://api.open-meteo.com/v1/forecast?latitude=${s.str("lat")}&longitude=${s.str("lon")}&current=temperature_2m,weather_code&hourly=weather_code&daily=temperature_2m_max,temperature_2m_min&forecast_days=2&timezone=auto"))
        Source.UPTIME -> siteUp(s.str("site")).let { Parse.addCheck(s.reading(src), LocalDate.now(), it) }
        Source.SPEED -> Parse.pageSpeed(json("https://www.googleapis.com/pagespeedonline/v5/runPagespeed?strategy=mobile&category=performance&url=${enc(s.str("site"))}&key=${enc(s.secret("psi"))}", timeout = 120_000))
        Source.SEARCH -> search(s)
        Source.VISITORS -> Parse.analytics(json("https://analyticsdata.googleapis.com/v1beta/properties/${s.str("ga4")}:runReport", google(s.secret("google")),
            """{"dateRanges":[{"startDate":"today","endDate":"today"}],"dimensions":[{"name":"hour"}],"metrics":[{"name":"activeUsers"}],"metricAggregations":["TOTAL"]}"""))
        Source.WORDPRESS -> Parse.wordpress(json(s.str("site").trimEnd('/') + "/wp-json/dot-widgets/v1/status", "Basic " + Base64.encodeToString("${s.str("wpuser")}:${s.secret("wppass")}".toByteArray(), Base64.NO_WRAP)), s.reading(src))
        Source.DEPLOY -> Parse.actions(json("https://api.github.com/repos/${s.str("repo")}/actions/runs?per_page=1", "Bearer " + s.secret("github"))) ?: throw Refused("no runs yet")
        Source.COMMITS -> json("https://api.github.com/graphql", "Bearer " + s.secret("github"), """{"query":"{viewer{contributionsCollection{contributionCalendar{weeks{contributionDays{contributionCount}}}}}}"}""")
            .let { if (it.has("errors")) throw Refused(it.getJSONArray("errors").toString().take(200)) else Parse.contributions(it) }
        Source.DOMAIN -> domain(s.host ?: throw Refused("no site"))
    }

    /** Refreshes what is due, all at the same time. Returns once everything has finished. */
    fun refresh(c: Context, which: Collection<Source>, force: Boolean) {
        val s = Store(c); val due = which.filter { s.ready(it) && (force || s.trouble(it) != null || s.age(it) > (it.everyMinutes - 5) * 60_000) }
        if (due.isEmpty()) return
        val pool = Executors.newFixedThreadPool(due.size)
        try { pool.invokeAll(due.map { src -> Callable {
            try { s.save(src, fetch(s, src)) } catch (e: Refused) { log(src, e); s.fail(src, Trouble.REFUSED) } catch (e: IOException) { log(src, e); s.fail(src, Trouble.OFFLINE) } catch (e: Exception) { log(src, e); s.fail(src, Trouble.REFUSED) }
            Render.update(c, W.entries.filter { it.source == src })
        } }) } finally { pool.shutdown() }
    }
    private fun log(s: Source, e: Exception) = android.util.Log.w("DotWidgets", "$s: ${e.javaClass.simpleName}")
}
