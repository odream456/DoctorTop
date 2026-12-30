package com.doktortop.app.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.doktortop.app.demo.DemoNetworkBlockedException
import com.doktortop.app.demo.DemoNetworkPolicy
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

data class HttpTransportResponse(val statusCode: Int, val body: String)

/**
 * Injectable low-level HTTP transport so automated tests can attach a spy transport
 * and prove ZERO remote transport invocations occur while Demo Mode is active.
 */
interface NetworkTransport {
    fun execute(url: String, method: String, body: String?, token: String?): HttpTransportResponse
}

object HttpUrlConnectionTransport : NetworkTransport {
    override fun execute(url: String, method: String, body: String?, token: String?): HttpTransportResponse {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 20_000
                readTimeout = 65_000
                setRequestProperty("Accept", "application/json")
                if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            HttpTransportResponse(status, raw)
        } finally {
            conn?.disconnect()
        }
    }
}

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>()
    data class Err(val code: String, val message: String, val httpStatus: Int = 0) : ApiResult<Nothing>()
}

data class AuthResponse(
    val token: String,
    val user: SessionUser,
    val demoMode: Boolean
)

object ApiClient {
    private val executor = Executors.newFixedThreadPool(4)
    private val main: Handler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile
    var transport: NetworkTransport = HttpUrlConnectionTransport

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun <T> runAsync(
        ctx: Context,
        method: String,
        path: String,
        body: JSONObject? = null,
        auth: Boolean = true,
        parser: (JSONObject, String) -> T,
        onDone: (ApiResult<T>) -> Unit
    ) {
        val appCtx = ctx.applicationContext
        val baseUrl = AppPrefs.serverUrl(appCtx)
        val token = if (auth) AppPrefs.token(appCtx) else null

        executor.execute {
            val result = executeSync(baseUrl, method, path, body, token, parser)
            if (result is ApiResult.Err && result.httpStatus == 401 && auth) {
                AppPrefs.clearSession(appCtx)
            }
            main.post { onDone(result) }
        }
    }

    internal fun <T> executeSync(
        baseUrl: String,
        method: String,
        path: String,
        body: JSONObject?,
        token: String?,
        parser: (JSONObject, String) -> T
    ): ApiResult<T> {
        val fullUrl = "${baseUrl.trimEnd('/')}$path"
        return try {
            // Central zero-network enforcement BEFORE touching transport
            DemoNetworkPolicy.assertRemoteAllowed(fullUrl)
            val response = transport.execute(fullUrl, method, body?.toString(), token)
            val status = response.statusCode
            val raw = response.body
            val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }

            if (status in 200..299) {
                ApiResult.Ok(parser(json, raw))
            } else {
                val errObj = json.optJSONObject("error")
                val code = errObj?.optString("code")?.ifBlank { "HTTP_$status" } ?: "HTTP_$status"
                val msg = errObj?.optString("message")?.ifBlank { "Request failed ($status)" } ?: "Request failed ($status)"
                ApiResult.Err(code, msg, status)
            }
        } catch (e: DemoNetworkBlockedException) {
            ApiResult.Err("DEMO_NETWORK_BLOCKED", e.message ?: "Remote network blocked in Demo Mode")
        } catch (e: IOException) {
            ApiResult.Err("NETWORK_ERROR", e.message ?: "Cannot reach DoctorTop server")
        } catch (e: Exception) {
            ApiResult.Err("CLIENT_ERROR", e.message ?: "Unexpected error")
        }
    }

    // ------------------------------------------------------------------ Global Geography & Emergency

    fun fetchGeoCatalog(ctx: Context, onDone: (ApiResult<GeoCatalog>) -> Unit) {
        runAsync(ctx, "GET", "/api/geo/catalog", auth = false, parser = { j, raw ->
            val cat = parseGeoCatalog(j)
            GeoCatalogStore.update(ctx, cat, raw)
            cat
        }, onDone = onDone)
    }

    fun checkHealth(ctx: Context, onDone: (ApiResult<Boolean>) -> Unit) {
        runAsync(ctx, "GET", "/api/health", auth = false, parser = { j, _ ->
            val demo = j.optBoolean("demoMode", false)
            AppPrefs.setDemoMode(ctx, demo)
            val version = j.optString("version", "")
            val capsArr = j.optJSONArray("capabilities")
            val caps = HashSet<String>()
            if (capsArr != null) {
                for (i in 0 until capsArr.length()) caps.add(capsArr.optString(i))
            }
            AppPrefs.saveServerCapabilities(ctx, version, caps)
            demo
        }, onDone = onDone)
    }

    // ------------------------------------------------------------------ Auth

    fun login(
        ctx: Context,
        identifier: String,
        password: String,
        rememberMe: Boolean = false,
        onDone: (ApiResult<AuthResponse>) -> Unit
    ) {
        val body = JSONObject().put("identifier", identifier).put("password", password)
        runAsync(ctx, "POST", "/api/auth/login", body = body, auth = false, parser = { j, _ ->
            val auth = AuthResponse(
                token = j.getString("token"),
                user = parseUser(j.getJSONObject("user")),
                demoMode = j.optBoolean("demoMode", false)
            )
            AppPrefs.saveSession(ctx, auth.token, auth.user, auth.demoMode, rememberMe)
            auth
        }, onDone = onDone)
    }

    fun registerPatient(
        ctx: Context,
        fullName: String,
        username: String,
        email: String?,
        password: String,
        phone: String,
        countryCode: String,
        preferredLanguage: String,
        rememberMe: Boolean = false,
        onDone: (ApiResult<AuthResponse>) -> Unit
    ) {
        val body = JSONObject()
            .put("fullName", fullName)
            .put("username", username)
            .put("password", password)
            .put("phone", phone)
            .put("countryCode", countryCode)
            .put("preferredLanguage", preferredLanguage)
        if (!email.isNullOrBlank()) body.put("email", email)

        runAsync(ctx, "POST", "/api/auth/register", body = body, auth = false, parser = { j, _ ->
            val auth = AuthResponse(
                token = j.getString("token"),
                user = parseUser(j.getJSONObject("user")),
                demoMode = j.optBoolean("demoMode", false)
            )
            AppPrefs.saveSession(ctx, auth.token, auth.user, auth.demoMode, rememberMe)
            auth
        }, onDone = onDone)
    }

    fun updateProfile(
        ctx: Context,
        fullName: String,
        phone: String,
        countryCode: String,
        preferredLanguage: String,
        onDone: (ApiResult<SessionUser>) -> Unit
    ) {
        val body = JSONObject()
            .put("fullName", fullName)
            .put("phone", phone)
            .put("countryCode", countryCode)
            .put("preferredLanguage", preferredLanguage)
        runAsync(ctx, "PATCH", "/api/auth/me", body = body, auth = true, parser = { j, _ ->
            val u = parseUser(j.getJSONObject("user"))
            AppPrefs.updateSessionUser(ctx, u)
            u
        }, onDone = onDone)
    }

    // ------------------------------------------------------------------ Patient Discovery

    fun listDoctors(
        ctx: Context,
        filter: DoctorFilter,
        lat: Double,
        lng: Double,
        onDone: (ApiResult<List<DoctorProfile>>) -> Unit
    ) {
        val qs = ArrayList<String>()
        qs.add("lat=$lat")
        qs.add("lng=$lng")
        if (filter.query.isNotBlank()) qs.add("q=${enc(filter.query)}")
        if (filter.countryCode.isNotBlank()) qs.add("countryCode=${enc(filter.countryCode)}")
        if (filter.region.isNotBlank()) qs.add("region=${enc(filter.region)}")
        if (filter.city.isNotBlank()) qs.add("city=${enc(filter.city)}")
        if (filter.district.isNotBlank()) qs.add("district=${enc(filter.district)}")
        if (filter.specialty.isNotBlank()) qs.add("specialty=${enc(filter.specialty)}")
        if (filter.clinicId.isNotBlank()) qs.add("clinicId=${enc(filter.clinicId)}")
        if (filter.language.isNotBlank()) qs.add("language=${enc(filter.language)}")
        if (filter.accessibility.isNotBlank()) qs.add("accessibility=${enc(filter.accessibility)}")
        filter.maxDistanceKm?.let { qs.add("maxDistanceKm=$it") }
        if (filter.maxFeeMinor != null && filter.currencyCode.isNotBlank()) {
            qs.add("maxFeeMinor=${filter.maxFeeMinor}")
            qs.add("currencyCode=${enc(filter.currencyCode)}")
        }
        if (filter.availableNow) qs.add("availableNow=true")
        if (filter.acceptingWalkIns) qs.add("acceptingWalkIns=true")

        runAsync(ctx, "GET", "/api/doctors?${qs.joinToString("&")}", auth = false, parser = { j, raw ->
            AppPrefs.setDemoMode(ctx, j.optBoolean("demoMode", false))
            LocalCache.saveRaw(ctx, "doctors", raw)
            parseList(j.optJSONArray("doctors")) { parseDoctor(it) }
        }, onDone = onDone)
    }

    fun getDoctorDetail(ctx: Context, doctorId: String, lat: Double, lng: Double, onDone: (ApiResult<DoctorProfile>) -> Unit) {
        runAsync(ctx, "GET", "/api/doctors/${enc(doctorId)}?lat=$lat&lng=$lng", auth = false, parser = { j, _ ->
            AppPrefs.setDemoMode(ctx, j.optBoolean("demoMode", false))
            parseDoctor(j.getJSONObject("doctor"))
        }, onDone = onDone)
    }

    fun listClinics(ctx: Context, countryCode: String?, lat: Double, lng: Double, onDone: (ApiResult<List<Clinic>>) -> Unit) {
        listClinicsFiltered(ctx, ClinicFilter(countryCode = countryCode ?: ""), lat, lng, onDone)
    }

    fun listClinicsFiltered(
        ctx: Context,
        filter: ClinicFilter,
        lat: Double,
        lng: Double,
        onDone: (ApiResult<List<Clinic>>) -> Unit
    ) {
        val qs = ArrayList<String>()
        qs.add("lat=$lat")
        qs.add("lng=$lng")
        if (filter.countryCode.isNotBlank()) qs.add("countryCode=${enc(filter.countryCode)}")
        if (filter.query.isNotBlank()) qs.add("q=${enc(filter.query)}")
        if (filter.specialty.isNotBlank()) qs.add("specialty=${enc(filter.specialty)}")
        if (filter.openNow) qs.add("openNow=true")
        if (filter.availableDoctors) qs.add("availableDoctors=true")
        if (filter.acceptingWalkIns) qs.add("acceptingWalkIns=true")
        if (filter.verifiedOnly) qs.add("verifiedOnly=true")
        filter.maxDistanceKm?.let { qs.add("maxDistanceKm=$it") }

        runAsync(ctx, "GET", "/api/clinics?${qs.joinToString("&")}", auth = true, parser = { j, raw ->
            AppPrefs.setDemoMode(ctx, j.optBoolean("demoMode", false))
            if (filter.query.isBlank() && !filter.openNow && !filter.availableDoctors && !filter.acceptingWalkIns && !filter.verifiedOnly) {
                LocalCache.saveRaw(ctx, "clinics", raw)
            }
            parseList(j.optJSONArray("clinics")) { parseClinic(it) }
        }, onDone = onDone)
    }

    fun getClinicDetail(ctx: Context, clinicId: String, lat: Double, lng: Double, onDone: (ApiResult<ClinicDetailData>) -> Unit) {
        runAsync(ctx, "GET", "/api/clinics/${enc(clinicId)}?lat=$lat&lng=$lng", auth = true, parser = { j, _ ->
            AppPrefs.setDemoMode(ctx, j.optBoolean("demoMode", false))
            ClinicDetailData(
                clinic = parseClinic(j.getJSONObject("clinic")),
                doctors = parseList(j.optJSONArray("doctors")) { parseDoctor(it) },
                operationalUpdates = parseList(j.optJSONArray("operationalUpdates")) { u ->
                    ClinicOperationalUpdate(
                        id = u.optString("id"),
                        entityType = u.optString("entityType", "CLINIC"),
                        doctorId = if (u.isNull("doctorId")) null else u.optString("doctorId"),
                        updateSource = u.optString("updateSource", "CLINIC_STAFF"),
                        summary = u.optJSONObject("changes")?.toString() ?: "",
                        timestamp = u.optLong("timestamp")
                    )
                }
            )
        }, onDone = { res ->
            // Backward compatibility fallback if connected to a 3.1.0 backend without /api/clinics/:id
            if (res is ApiResult.Err && res.httpStatus == 404) {
                listClinics(ctx, null, lat, lng) { cRes ->
                    if (cRes is ApiResult.Ok) {
                        val found = cRes.data.find { it.id == clinicId }
                        if (found != null) {
                            listDoctors(ctx, DoctorFilter(clinicId = clinicId), lat, lng) { dRes ->
                                val docs = if (dRes is ApiResult.Ok) dRes.data else emptyList()
                                onDone(ApiResult.Ok(ClinicDetailData(found, docs)))
                            }
                        } else {
                            onDone(res)
                        }
                    } else {
                        onDone(res)
                    }
                }
            } else {
                onDone(res)
            }
        })
    }

    // ------------------------------------------------------------------ Saved Clinics & Notifications (4.0)

    fun listSavedClinics(ctx: Context, lat: Double, lng: Double, onDone: (ApiResult<List<Clinic>>) -> Unit) {
        runAsync(ctx, "GET", "/api/saved-clinics?lat=$lat&lng=$lng", auth = true, parser = { j, _ ->
            parseList(j.optJSONArray("clinics")) { parseClinic(it) }
        }, onDone = onDone)
    }

    fun saveClinic(ctx: Context, clinicId: String, onDone: (ApiResult<Boolean>) -> Unit) {
        runAsync(ctx, "POST", "/api/saved-clinics/${enc(clinicId)}", auth = true, parser = { j, _ ->
            j.optBoolean("saved", true)
        }, onDone = onDone)
    }

    fun unsaveClinic(ctx: Context, clinicId: String, onDone: (ApiResult<Boolean>) -> Unit) {
        runAsync(ctx, "DELETE", "/api/saved-clinics/${enc(clinicId)}", auth = true, parser = { _, _ ->
            false
        }, onDone = onDone)
    }

    fun listNotifications(ctx: Context, onDone: (ApiResult<NotificationsResponse>) -> Unit) {
        runAsync(ctx, "GET", "/api/notifications", auth = true, parser = { j, _ ->
            NotificationsResponse(
                unreadCount = j.optInt("unreadCount"),
                notifications = parseList(j.optJSONArray("notifications")) { n ->
                    AppNotification(
                        id = n.optString("id"),
                        type = n.optString("type"),
                        title = n.optString("title"),
                        body = n.optString("body"),
                        entityType = if (n.isNull("entityType")) null else n.optString("entityType"),
                        entityId = if (n.isNull("entityId")) null else n.optString("entityId"),
                        read = n.optBoolean("read"),
                        readAt = if (n.isNull("readAt")) null else n.optLong("readAt"),
                        createdAt = n.optLong("createdAt")
                    )
                }
            )
        }, onDone = onDone)
    }

    fun markNotificationRead(ctx: Context, notificationId: String, onDone: (ApiResult<Boolean>) -> Unit) {
        runAsync(ctx, "POST", "/api/notifications/${enc(notificationId)}/read", auth = true, parser = { _, _ ->
            true
        }, onDone = onDone)
    }

    fun markAllNotificationsRead(ctx: Context, onDone: (ApiResult<Boolean>) -> Unit) {
        runAsync(ctx, "POST", "/api/notifications/read-all", auth = true, parser = { _, _ ->
            true
        }, onDone = onDone)
    }

    // ------------------------------------------------------------------ Digital Visit Pass Verification & Check-In (4.0)

    fun verifyVisitPass(ctx: Context, passTokenOrRef: String, onDone: (ApiResult<PassVerificationResult>) -> Unit) {
        val body = JSONObject().put("passToken", passTokenOrRef.trim())
        runAsync(ctx, "POST", "/api/visit-passes/verify", body = body, auth = true, parser = { j, _ ->
            PassVerificationResult(
                verificationStatus = j.optString("verificationStatus", "INVALID"),
                valid = j.optBoolean("valid", false),
                message = j.optString("message", ""),
                visit = j.optJSONObject("visit")?.let { parseVisit(it) }
            )
        }, onDone = onDone)
    }

    fun checkInVisitPass(ctx: Context, passTokenOrRef: String, onDone: (ApiResult<PassVerificationResult>) -> Unit) {
        val body = JSONObject().put("passToken", passTokenOrRef.trim())
        runAsync(ctx, "POST", "/api/visit-passes/check-in", body = body, auth = true, parser = { j, _ ->
            PassVerificationResult(
                verificationStatus = j.optString("verificationStatus", "CHECKED_IN"),
                valid = j.optBoolean("valid", true),
                message = j.optString("message", ""),
                visit = j.optJSONObject("visit")?.let { parseVisit(it) }
            )
        }, onDone = onDone)
    }

    fun adminUpdateClinicPulse(
        ctx: Context,
        clinicId: String,
        clinicStatus: String,
        queueWaitMinutes: Int?,
        description: String? = null,
        onDone: (ApiResult<Clinic>) -> Unit
    ) {
        val body = JSONObject().put("clinicStatus", clinicStatus)
        if (queueWaitMinutes == null) body.put("queueWaitMinutes", JSONObject.NULL) else body.put("queueWaitMinutes", queueWaitMinutes)
        if (description != null) body.put("description", description)
        runAsync(ctx, "PATCH", "/api/admin/clinics/${enc(clinicId)}/pulse", body = body, auth = true, parser = { j, _ ->
            parseClinic(j.getJSONObject("clinic"))
        }, onDone = { res ->
            if (res is ApiResult.Err && res.httpStatus == 404) {
                adminUpdateClinicStatus(ctx, clinicId, clinicStatus, queueWaitMinutes, onDone)
            } else {
                onDone(res)
            }
        })
    }

    // ------------------------------------------------------------------ DoctorTop 5.0: Navigator, Compare, Slots, Live Queue, Prep & Feedback

    fun recommendClinics(
        ctx: Context,
        specialty: String,
        language: String,
        openNow: Boolean,
        walkInsOnly: Boolean,
        countryCode: String,
        lat: Double,
        lng: Double,
        onDone: (ApiResult<List<NavigatorRecommendation>>) -> Unit
    ) {
        val body = JSONObject()
            .put("specialty", specialty)
            .put("language", language)
            .put("openNow", openNow)
            .put("walkInsOnly", walkInsOnly)
            .put("countryCode", countryCode)
            .put("lat", lat)
            .put("lng", lng)
        runAsync(ctx, "POST", "/api/navigator/recommend", body = body, auth = false, parser = { j, _ ->
            parseList(j.optJSONArray("recommendations")) { o ->
                NavigatorRecommendation(
                    clinic = parseClinic(o.getJSONObject("clinic")),
                    matchingDoctorsCount = o.optInt("matchingDoctorsCount"),
                    openSlotsCount = o.optInt("openSlotsCount"),
                    matchScore = o.optInt("matchScore"),
                    matchReasons = parseStringList(o.optJSONArray("matchReasons"))
                )
            }
        }, onDone = onDone)
    }

    fun compareClinics(ctx: Context, clinicIds: List<String>, lat: Double, lng: Double, onDone: (ApiResult<List<ClinicComparisonItem>>) -> Unit) {
        val idsParam = enc(clinicIds.take(3).joinToString(","))
        runAsync(ctx, "GET", "/api/clinics/compare?ids=$idsParam&lat=$lat&lng=$lng", auth = true, parser = { j, _ ->
            parseList(j.optJSONArray("clinics")) { o ->
                val feeObj = o.optJSONObject("verifiedFeeRange")
                val feeLabel = feeObj?.let {
                    val min = it.optString("minDecimal")
                    val max = it.optString("maxDecimal")
                    val cur = it.optString("currencyCode")
                    if (min == max) "$min $cur" else "$min – $max $cur"
                }
                val fb = o.optJSONObject("feedbackSummary")
                ClinicComparisonItem(
                    clinic = parseClinic(o.getJSONObject("clinic")),
                    specialties = parseStringList(o.optJSONArray("specialties")),
                    doctorsCount = o.optInt("doctorsCount"),
                    verifiedOnSiteDoctorsCount = o.optInt("verifiedOnSiteDoctorsCount"),
                    languages = parseStringList(o.optJSONArray("languages")),
                    openSlotsCount = o.optInt("openSlotsCount"),
                    verifiedFeeRangeLabel = feeLabel,
                    accessibility = parseStringList(o.optJSONArray("accessibility")),
                    contactPhone = if (o.isNull("contactPhone")) null else o.optString("contactPhone"),
                    feedbackAverage = if (fb == null || fb.isNull("averageStars")) null else fb.optDouble("averageStars"),
                    feedbackCount = fb?.optInt("count") ?: 0
                )
            }
        }, onDone = onDone)
    }

    fun getMyQueue(ctx: Context, onDone: (ApiResult<QueueTicket?>) -> Unit) {
        runAsync(ctx, "GET", "/api/queue/my", auth = true, parser = { j, _ ->
            val t = j.optJSONObject("ticket")
            if (t == null) null else parseQueueTicket(t)
        }, onDone = onDone)
    }

    fun getClinicQueue(ctx: Context, clinicId: String, onDone: (ApiResult<ClinicQueueData>) -> Unit) {
        runAsync(ctx, "GET", "/api/admin/clinics/${enc(clinicId)}/queue", auth = true, parser = { j, _ ->
            val st = j.optJSONObject("stats")
            ClinicQueueData(
                clinicId = j.optString("clinicId"),
                clinicName = j.optString("clinicName"),
                queueDate = j.optString("queueDate"),
                queuePaused = j.optBoolean("queuePaused"),
                avgObservedWaitMinutes = if (j.isNull("avgObservedWaitMinutes")) null else j.optInt("avgObservedWaitMinutes"),
                waitingCount = st?.optInt("waiting") ?: 0,
                calledCount = st?.optInt("called") ?: 0,
                inServiceCount = st?.optInt("inService") ?: 0,
                completedCount = st?.optInt("completed") ?: 0,
                entries = parseList(j.optJSONArray("entries")) { parseQueueTicket(it) }
            )
        }, onDone = onDone)
    }

    fun callNextInQueue(ctx: Context, clinicId: String, onDone: (ApiResult<QueueTicket>) -> Unit) {
        runAsync(ctx, "POST", "/api/admin/clinics/${enc(clinicId)}/queue/call-next", auth = true, parser = { j, _ ->
            parseQueueTicket(j.getJSONObject("entry"))
        }, onDone = onDone)
    }

    fun transitionQueueEntry(ctx: Context, entryId: String, action: String, onDone: (ApiResult<QueueTicket>) -> Unit) {
        val body = JSONObject().put("action", action)
        runAsync(ctx, "POST", "/api/admin/queue/${enc(entryId)}/transition", body = body, auth = true, parser = { j, _ ->
            parseQueueTicket(j.getJSONObject("entry"))
        }, onDone = onDone)
    }

    fun setClinicQueuePaused(ctx: Context, clinicId: String, paused: Boolean, onDone: (ApiResult<Boolean>) -> Unit) {
        val body = JSONObject().put("paused", paused)
        runAsync(ctx, "PATCH", "/api/admin/clinics/${enc(clinicId)}/queue/pause", body = body, auth = true, parser = { j, _ ->
            j.optBoolean("queuePaused")
        }, onDone = onDone)
    }

    fun getVisitPreparation(ctx: Context, visitId: String, onDone: (ApiResult<VisitPreparation>) -> Unit) {
        runAsync(ctx, "GET", "/api/visit-requests/${enc(visitId)}/preparation", auth = true, parser = { j, _ ->
            parsePreparation(j.getJSONObject("preparation"))
        }, onDone = onDone)
    }

    fun saveVisitPreparation(
        ctx: Context,
        visitId: String,
        checklist: List<PrepChecklistItem>,
        questionsText: String,
        personalNotes: String,
        shareQuestionsWithClinic: Boolean,
        onDone: (ApiResult<VisitPreparation>) -> Unit
    ) {
        val arr = JSONArray()
        for (item in checklist) {
            arr.put(JSONObject().put("id", item.id).put("label", item.label).put("done", item.done))
        }
        val body = JSONObject()
            .put("checklist", arr)
            .put("questionsText", questionsText)
            .put("personalNotes", personalNotes)
            .put("shareQuestionsWithClinic", shareQuestionsWithClinic)
        runAsync(ctx, "PUT", "/api/visit-requests/${enc(visitId)}/preparation", body = body, auth = true, parser = { j, _ ->
            parsePreparation(j.getJSONObject("preparation"))
        }, onDone = onDone)
    }

    fun submitVerifiedReview(
        ctx: Context,
        doctorId: String,
        stars: Int,
        comment: String,
        anonymousDisplay: Boolean,
        onDone: (ApiResult<DoctorProfile>) -> Unit
    ) {
        val body = JSONObject()
            .put("stars", stars)
            .put("comment", comment)
            .put("anonymousDisplay", anonymousDisplay)
        runAsync(ctx, "POST", "/api/doctors/${enc(doctorId)}/reviews", body = body, auth = true, parser = { j, _ ->
            parseDoctor(j.getJSONObject("doctor"))
        }, onDone = onDone)
    }

    private fun parseQueueTicket(o: JSONObject) = QueueTicket(
        id = o.optString("id"),
        clinicId = o.optString("clinicId"),
        clinicName = o.optString("clinicName"),
        doctorId = if (o.isNull("doctorId")) null else o.optString("doctorId"),
        doctorName = o.optString("doctorName"),
        visitRequestId = o.optString("visitRequestId"),
        confirmationRef = o.optString("confirmationRef"),
        ticketNumber = o.optString("ticketNumber"),
        queueDate = o.optString("queueDate"),
        status = o.optString("status", "WAITING"),
        positionOrder = o.optInt("positionOrder"),
        peopleAhead = o.optInt("peopleAhead"),
        approximatePosition = o.optInt("approximatePosition", 1),
        currentCalledTicket = if (o.isNull("currentCalledTicket")) null else o.optString("currentCalledTicket"),
        estimatedWaitMinutes = if (o.isNull("estimatedWaitMinutes")) null else o.optInt("estimatedWaitMinutes"),
        queuePaused = o.optBoolean("queuePaused"),
        patientName = o.optString("patientName"),
        updatedAt = o.optLong("updatedAt")
    )

    private fun parsePreparation(o: JSONObject) = VisitPreparation(
        visitRequestId = o.optString("visitRequestId"),
        requiredDocuments = parseStringList(o.optJSONArray("requiredDocuments")),
        checklist = parseList(o.optJSONArray("checklist")) { i ->
            PrepChecklistItem(i.optString("id"), i.optString("label"), i.optBoolean("done"))
        },
        questionsText = o.optString("questionsText"),
        personalNotes = o.optString("personalNotes"),
        shareQuestionsWithClinic = o.optBoolean("shareQuestionsWithClinic"),
        updatedAt = if (o.isNull("updatedAt")) null else o.optLong("updatedAt"),
        timeline = parseList(o.optJSONArray("timeline")) { e ->
            TimelineEvent(e.optString("id"), e.optString("eventType"), e.optLong("timestamp"))
        }
    )

    // ------------------------------------------------------------------ Go-Ready Confirmation

    fun createVisitRequest(
        ctx: Context,
        doctorId: String,
        arrivalWindowMinutes: Int,
        requestedArrivalStart: Long,
        requestedArrivalEnd: Long,
        patientNote: String = "",
        onDone: (ApiResult<VisitRequest>) -> Unit
    ) {
        val body = JSONObject()
            .put("doctorId", doctorId)
            .put("arrivalWindowMinutes", arrivalWindowMinutes)
            .put("requestedArrivalStart", requestedArrivalStart)
            .put("requestedArrivalEnd", requestedArrivalEnd)
            .put("patientNote", patientNote.trim())
        runAsync(ctx, "POST", "/api/visit-requests", body = body, auth = true, parser = { j, _ ->
            parseVisit(j.getJSONObject("visitRequest"))
        }, onDone = onDone)
    }

    fun listVisitRequests(ctx: Context, onDone: (ApiResult<List<VisitRequest>>) -> Unit) {
        runAsync(ctx, "GET", "/api/visit-requests", auth = true, parser = { j, raw ->
            LocalCache.saveRaw(ctx, "visits", raw)
            parseList(j.optJSONArray("visitRequests")) { parseVisit(it) }
        }, onDone = onDone)
    }

    fun getVisitRequest(ctx: Context, visitId: String, onDone: (ApiResult<VisitRequest>) -> Unit) {
        runAsync(ctx, "GET", "/api/visit-requests/${enc(visitId)}", auth = true, parser = { j, _ ->
            parseVisit(j.getJSONObject("visitRequest"))
        }, onDone = onDone)
    }

    fun patientActOnVisit(ctx: Context, visitId: String, action: String, onDone: (ApiResult<VisitRequest>) -> Unit) {
        val body = JSONObject().put("action", action)
        runAsync(ctx, "POST", "/api/visit-requests/${enc(visitId)}/patient-action", body = body, auth = true, parser = { j, _ ->
            parseVisit(j.getJSONObject("visitRequest"))
        }, onDone = onDone)
    }

    fun respondToVisit(
        ctx: Context,
        visitId: String,
        action: String,
        message: String = "",
        alternativeStart: Long? = null,
        alternativeEnd: Long? = null,
        onDone: (ApiResult<VisitRequest>) -> Unit
    ) {
        val body = JSONObject().put("action", action).put("message", message)
        alternativeStart?.let { body.put("alternativeStart", it) }
        alternativeEnd?.let { body.put("alternativeEnd", it) }
        runAsync(ctx, "POST", "/api/visit-requests/${enc(visitId)}/respond", body = body, auth = true, parser = { j, _ ->
            parseVisit(j.getJSONObject("visitRequest"))
        }, onDone = onDone)
    }

    // ------------------------------------------------------------------ Doctor Dashboard

    fun getDoctorDashboard(ctx: Context, onDone: (ApiResult<DoctorDashboardData>) -> Unit) {
        runAsync(ctx, "GET", "/api/doctor/dashboard", auth = true, parser = { j, _ ->
            val demo = j.optBoolean("demoMode", true)
            AppPrefs.setDemoMode(ctx, demo)
            DoctorDashboardData(
                demoMode = demo,
                doctor = parseDoctor(j.getJSONObject("doctor")),
                pendingRequests = parseList(j.optJSONArray("pendingRequests")) { parseVisit(it) },
                activeVisits = parseList(j.optJSONArray("activeVisits")) { parseVisit(it) },
                recentRequests = parseList(j.optJSONArray("recentRequests")) { parseVisit(it) },
                statusHistory = parseList(j.optJSONArray("statusHistory")) { e ->
                    VerificationEventItem(
                        id = e.optString("id"),
                        doctorName = "",
                        verificationType = e.optString("type"),
                        result = e.optString("result"),
                        notes = e.optString("notes"),
                        timestamp = e.optLong("timestamp")
                    )
                }
            )
        }, onDone = onDone)
    }

    fun updateDoctorAvailability(
        ctx: Context,
        action: String,
        clinicCode: String? = null,
        walkInCapacity: Int? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        onDone: (ApiResult<DoctorProfile>) -> Unit
    ) {
        val body = JSONObject().put("action", action)
        clinicCode?.let { body.put("clinicCode", it) }
        walkInCapacity?.let { body.put("walkInCapacity", it) }
        latitude?.let { body.put("latitude", it) }
        longitude?.let { body.put("longitude", it) }
        runAsync(ctx, "POST", "/api/doctor/availability", body = body, auth = true, parser = { j, _ ->
            parseDoctor(j.getJSONObject("doctor"))
        }, onDone = onDone)
    }

    // ------------------------------------------------------------------ Clinic Admin

    fun getAdminDashboard(ctx: Context, onDone: (ApiResult<AdminDashboardData>) -> Unit) {
        runAsync(ctx, "GET", "/api/admin/dashboard", auth = true, parser = { j, _ ->
            val demo = j.optBoolean("demoMode", true)
            AppPrefs.setDemoMode(ctx, demo)
            val k = j.getJSONObject("kpis")
            val a = j.getJSONObject("analytics")
            val geoCov = a.optJSONObject("geographicCoverage")
            val breakdown = a.optJSONObject("dataBreakdown")
            AdminDashboardData(
                demoMode = demo,
                clinics = parseList(j.optJSONArray("clinics")) { parseClinic(it) },
                kpis = AdminKpis(
                    totalDoctors = k.optInt("totalDoctors"),
                    verifiedOnSite = k.optInt("verifiedOnSite"),
                    acceptingWalkIns = k.optInt("acceptingWalkIns"),
                    onBreak = k.optInt("onBreak"),
                    needsRefresh = k.optInt("needsRefresh"),
                    pendingRequests = k.optInt("pendingRequests"),
                    acceptedRequests = k.optInt("acceptedRequests"),
                    cancelledRequests = k.optInt("cancelledRequests"),
                    todayActivityCount = k.optInt("todayActivityCount")
                ),
                doctors = parseList(j.optJSONArray("doctors")) { parseDoctor(it) },
                visitRequests = parseList(j.optJSONArray("visitRequests")) { parseVisit(it) },
                verificationEvents = parseList(j.optJSONArray("verificationEvents")) { e ->
                    VerificationEventItem(
                        id = e.optString("id"),
                        doctorName = e.optString("doctorName"),
                        verificationType = e.optString("verificationType"),
                        result = e.optString("result"),
                        notes = e.optString("notes"),
                        timestamp = e.optLong("timestamp")
                    )
                },
                analytics = AnalyticsSummary(
                    totalRequests = a.optInt("totalRequests"),
                    confirmedCount = a.optInt("confirmedCount"),
                    alternativeOfferedCount = a.optInt("alternativeOfferedCount"),
                    declinedCount = a.optInt("declinedCount"),
                    expiredCount = a.optInt("expiredCount"),
                    cancelledCount = a.optInt("cancelledCount"),
                    confirmedArrivals = a.optInt("confirmedArrivals"),
                    avgResponseSeconds = if (a.isNull("avgResponseSeconds")) null else a.optInt("avgResponseSeconds"),
                    openWalkInCapacity = a.optInt("currentOpenWalkInCapacity"),
                    countriesCount = geoCov?.optInt("countriesCount") ?: 1,
                    demoRequests = breakdown?.optInt("demoRequests") ?: 0,
                    realRequests = breakdown?.optInt("realRequests") ?: 0
                )
            )
        }, onDone = onDone)
    }

    fun adminVerifyDoctor(ctx: Context, doctorId: String, present: Boolean, onDone: (ApiResult<DoctorProfile>) -> Unit) {
        val body = JSONObject().put("present", present)
        runAsync(ctx, "POST", "/api/admin/doctors/${enc(doctorId)}/verify", body = body, auth = true, parser = { j, _ ->
            parseDoctor(j.getJSONObject("doctor"))
        }, onDone = onDone)
    }

    fun adminRotateQr(ctx: Context, clinicId: String, onDone: (ApiResult<QrVerification>) -> Unit) {
        runAsync(ctx, "POST", "/api/admin/clinics/${enc(clinicId)}/qr/rotate", auth = true, parser = { j, _ ->
            parseQr(j.getJSONObject("qrVerification"))
        }, onDone = onDone)
    }

    fun adminUpdateClinicStatus(ctx: Context, clinicId: String, status: String, queueWaitMinutes: Int?, onDone: (ApiResult<Clinic>) -> Unit) {
        val body = JSONObject().put("clinicStatus", status)
        if (queueWaitMinutes == null) body.put("queueWaitMinutes", JSONObject.NULL) else body.put("queueWaitMinutes", queueWaitMinutes)
        runAsync(ctx, "PATCH", "/api/admin/clinics/${enc(clinicId)}/status", body = body, auth = true, parser = { j, _ ->
            parseClinic(j.getJSONObject("clinic"))
        }, onDone = onDone)
    }

    // ------------------------------------------------------------------ Parsers

    fun parseGeoCatalog(o: JSONObject): GeoCatalog = GeoCatalog(
        demoMode = o.optBoolean("demoMode", false),
        defaultDemoLocationId = if (o.isNull("defaultDemoLocationId")) null else o.optString("defaultDemoLocationId"),
        countries = parseList(o.optJSONArray("countries")) { c ->
            CountryInfo(
                code = c.getString("code"),
                names = parseStringMap(c.optJSONObject("name")),
                callingCode = c.optString("callingCode"),
                defaultCurrency = c.optString("defaultCurrency", "USD"),
                defaultTimezone = c.optString("defaultTimezone", "UTC"),
                defaultLanguage = c.optString("defaultLanguage", "en"),
                adminDivisionLabel = if (c.isNull("adminDivisionLabel")) null else c.optString("adminDivisionLabel"),
                hasDistricts = c.optBoolean("hasDistricts", false)
            )
        },
        locations = parseList(o.optJSONArray("locations")) { l ->
            GeoLocation(
                id = l.getString("id"),
                countryCode = l.getString("countryCode"),
                regionName = if (l.isNull("regionName")) null else l.optString("regionName"),
                cityName = l.optString("cityName"),
                districtName = if (l.isNull("districtName")) null else l.optString("districtName"),
                latitude = l.optDouble("latitude"),
                longitude = l.optDouble("longitude"),
                timezone = l.optString("timezone", "UTC"),
                isDefaultDemo = l.optBoolean("isDefaultDemo", false)
            )
        },
        emergencyContacts = parseList(o.optJSONArray("emergencyContacts")) { e ->
            EmergencyContact(
                id = e.getString("id"),
                countryCode = e.getString("countryCode"),
                regionName = if (e.isNull("regionName")) null else e.optString("regionName"),
                category = e.optString("category"),
                phoneNumber = e.optString("phoneNumber"),
                instructions = parseStringMap(e.optJSONObject("instructions")),
                sourceName = e.optString("sourceName"),
                verifiedAt = e.optString("verifiedAt"),
                verificationStatus = e.optString("verificationStatus")
            )
        }
    )

    private fun <T> parseList(arr: JSONArray?, item: (JSONObject) -> T): List<T> {
        if (arr == null) return emptyList()
        val out = ArrayList<T>(arr.length())
        for (i in 0 until arr.length()) out.add(item(arr.getJSONObject(i)))
        return out
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) out.add(arr.optString(i))
        return out
    }

    private fun parseStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optString(k)
        }
        return out
    }

    private fun parseUser(o: JSONObject) = SessionUser(
        id = o.getString("id"),
        role = Role.parse(o.optString("role")),
        fullName = o.optString("fullName"),
        username = o.optString("username"),
        email = if (o.isNull("email")) null else o.optString("email"),
        phone = o.optString("phone"),
        phoneVerified = o.optBoolean("phoneVerified", false),
        countryCode = if (o.isNull("countryCode")) null else o.optString("countryCode"),
        preferredLanguage = o.optString("preferredLanguage", "en"),
        clinicId = if (o.isNull("clinicId")) null else o.optString("clinicId"),
        accountStatus = o.optString("accountStatus", "ACTIVE"),
        dataSource = o.optString("dataSource", "USER_PROVIDED")
    )

    private fun parseQr(o: JSONObject) = QrVerification(
        active = o.optBoolean("active"),
        code = if (o.isNull("code")) null else o.optString("code"),
        qrPayload = if (o.isNull("qrPayload")) null else o.optString("qrPayload"),
        expiresAt = if (o.isNull("expiresAt")) null else o.optLong("expiresAt"),
        remainingSeconds = o.optInt("remainingSeconds")
    )

    fun parseClinicPublic(o: JSONObject): Clinic = parseClinic(o)
    fun parseDoctorPublic(o: JSONObject): DoctorProfile = parseDoctor(o)
    fun parseVisitPublic(o: JSONObject): VisitRequest = parseVisit(o)

    private fun parseClinicPulse(o: JSONObject?): ClinicPulse? {
        if (o == null) return null
        val nextWin = o.optJSONObject("nextAvailableWindow")
        return ClinicPulse(
            clinicStatus = o.optString("clinicStatus", "UNKNOWN"),
            doctorStatus = o.optString("doctorStatus", "UNKNOWN"),
            walkInStatus = o.optString("walkInStatus", "UNKNOWN"),
            availableDoctorsCount = o.optInt("availableDoctorsCount"),
            acceptingWalkInsCount = o.optInt("acceptingWalkInsCount"),
            totalDoctorsCount = o.optInt("totalDoctorsCount"),
            waitEstimateMinutes = if (o.isNull("waitEstimateMinutes")) null else o.optInt("waitEstimateMinutes"),
            nextAvailableWindowStart = nextWin?.optLong("start")?.takeIf { it > 0L },
            nextAvailableWindowEnd = nextWin?.optLong("end")?.takeIf { it > 0L },
            freshness = Freshness.parse(o.optString("freshness")),
            freshWindowMinutes = o.optInt("freshWindowMinutes", 15),
            lastUpdatedAt = if (o.isNull("lastUpdatedAt")) null else o.optLong("lastUpdatedAt"),
            minutesSinceUpdate = if (o.isNull("minutesSinceUpdate")) null else o.optInt("minutesSinceUpdate"),
            source = o.optString("source", "UNCONFIRMED"),
            verifiedClinic = o.optBoolean("verifiedClinic", false)
        )
    }

    private fun parseClinic(o: JSONObject): Clinic {
        val lc = o.optJSONObject("localClock")
        val clockLabel = lc?.let { "${it.optString("formattedTime")} ${it.optString("tzName")}" }
        return Clinic(
            id = o.getString("id"),
            name = o.optString("name"),
            countryCode = o.optString("countryCode", "UZ"),
            regionName = if (o.isNull("regionName")) null else o.optString("regionName"),
            city = o.optString("city"),
            district = if (o.isNull("district")) null else o.optString("district"),
            address = o.optString("address"),
            latitude = o.optDouble("latitude", 0.0),
            longitude = o.optDouble("longitude", 0.0),
            timezone = o.optString("timezone", "UTC"),
            currencyCode = o.optString("currencyCode", "USD"),
            contactPhone = o.optString("contactPhone"),
            verifiedStatus = o.optString("verifiedStatus", "UNVERIFIED"),
            clinicStatus = ClinicStatus.parse(o.optString("clinicStatus")),
            openingHours = parseStringMap(o.optJSONObject("openingHours")),
            localClockLabel = clockLabel,
            accessibility = parseStringList(o.optJSONArray("accessibility")),
            queueWaitAvailable = o.optBoolean("queueWaitAvailable", false),
            queueWaitMinutes = if (o.isNull("queueWaitMinutes")) null else o.optInt("queueWaitMinutes"),
            dataSource = o.optString("dataSource", "DEMO"),
            totalDoctors = o.optInt("totalDoctors"),
            verifiedOnSiteCount = o.optInt("verifiedOnSiteCount"),
            acceptingWalkInsCount = o.optInt("acceptingWalkInsCount"),
            distanceKm = if (o.isNull("distanceKm")) null else o.optDouble("distanceKm"),
            qrVerification = o.optJSONObject("qrVerification")?.let { parseQr(it) },
            description = o.optString("description", ""),
            specialties = parseStringList(o.optJSONArray("specialties")),
            clinicPulse = parseClinicPulse(o.optJSONObject("clinicPulse")),
            isSaved = o.optBoolean("isSaved", false)
        )
    }

    private fun parseAvailability(o: JSONObject) = Availability(
        clinicStatus = ClinicStatus.parse(o.optString("clinicStatus")),
        clinicOpen = o.optBoolean("clinicOpen"),
        shiftStatus = ShiftStatus.parse(o.optString("shiftStatus")),
        onSiteStatus = OnSiteStatus.parse(o.optString("onSiteStatus")),
        walkInStatus = WalkInStatus.parse(o.optString("walkInStatus")),
        walkInCapacityRemaining = if (o.isNull("walkInCapacityRemaining")) null else o.optInt("walkInCapacityRemaining"),
        freshness = Freshness.parse(o.optString("freshness")),
        doctorVerifiedOnSite = o.optBoolean("doctorVerifiedOnSite"),
        acceptingWalkInsNow = o.optBoolean("acceptingWalkInsNow"),
        needsRefresh = o.optBoolean("needsRefresh"),
        lastUpdatedAt = o.optLong("lastUpdatedAt"),
        minutesSinceUpdate = if (o.isNull("minutesSinceUpdate")) null else o.optInt("minutesSinceUpdate"),
        verificationMethod = o.optString("verificationMethod", "NONE"),
        verifiedBy = if (o.isNull("verifiedBy")) null else o.optString("verifiedBy"),
        verificationExpiry = o.optLong("verificationExpiry"),
        expiresAt = o.optLong("expiresAt")
    )

    private fun parseDoctor(o: JSONObject): DoctorProfile {
        val rev = o.optJSONObject("reviewSummary")
        val feeObj = o.optJSONObject("consultationFee")
        val fee = if (feeObj != null && feeObj.optBoolean("verified")) {
            ConsultationFee(
                minorUnits = feeObj.optLong("minorUnits"),
                decimalString = feeObj.optString("decimalString"),
                currencyCode = feeObj.optString("currencyCode", "USD"),
                exponent = feeObj.optInt("exponent", 2),
                verified = true
            )
        } else null

        return DoctorProfile(
            id = o.getString("id"),
            clinicId = o.optString("clinicId"),
            fullName = o.optString("fullName"),
            specialty = o.optString("specialty"),
            qualificationStatus = o.optString("qualificationStatus", "UNVERIFIED"),
            qualifications = parseStringMap(o.optJSONObject("qualifications")),
            experienceYears = if (o.isNull("experienceYears")) null else o.optInt("experienceYears"),
            languages = parseStringList(o.optJSONArray("languages")),
            services = parseStringList(o.optJSONArray("services")),
            profileImage = if (o.isNull("profileImage")) null else o.optString("profileImage"),
            consultationFee = fee,
            feeVerified = o.optBoolean("feeVerified"),
            workingSchedule = parseStringMap(o.optJSONObject("workingSchedule")),
            accountStatus = o.optString("accountStatus", "ACTIVE"),
            dataSource = o.optString("dataSource", "DEMO"),
            distanceKm = if (o.isNull("distanceKm")) null else o.optDouble("distanceKm"),
            clinic = parseClinic(o.getJSONObject("clinic")),
            availability = parseAvailability(o.getJSONObject("availability")),
            queueWaitAvailable = o.optBoolean("queueWaitAvailable"),
            queueWaitMinutes = if (o.isNull("queueWaitMinutes")) null else o.optInt("queueWaitMinutes"),
            reviewAverage = if (rev == null || rev.isNull("averageStars")) null else rev.optDouble("averageStars"),
            reviewCount = rev?.optInt("count") ?: 0,
            credentials = parseList(o.optJSONArray("credentials")) { c ->
                DoctorCredential(
                    id = c.optString("id"),
                    issuingCountryCode = c.optString("issuingCountryCode"),
                    licensingAuthority = c.optString("licensingAuthority"),
                    credentialReference = c.optString("credentialReference"),
                    verificationMethod = c.optString("verificationMethod"),
                    verificationStatus = c.optString("verificationStatus"),
                    verifiedAt = if (c.isNull("verifiedAt")) null else c.optLong("verifiedAt"),
                    expiresAt = if (c.isNull("expiresAt")) null else c.optLong("expiresAt")
                )
            },
            reviews = parseList(o.optJSONArray("reviews")) { r ->
                ReviewItem(
                    id = r.optString("id"),
                    authorName = r.optString("authorName"),
                    stars = r.optInt("stars"),
                    comment = r.optString("comment"),
                    createdAt = r.optLong("createdAt"),
                    verifiedVisit = r.optBoolean("verifiedVisit", true)
                )
            }
        )
    }

    private fun parseVisit(o: JSONObject) = VisitRequest(
        id = o.getString("id"),
        confirmationRef = o.optString("confirmationRef"),
        patientId = o.optString("patientId"),
        patientName = o.optString("patientName"),
        doctorId = o.optString("doctorId"),
        doctorName = o.optString("doctorName"),
        doctorSpecialty = o.optString("doctorSpecialty"),
        clinicId = o.optString("clinicId"),
        clinicName = o.optString("clinicName"),
        clinicAddress = o.optString("clinicAddress"),
        clinicPhone = o.optString("clinicPhone"),
        clinicLatitude = o.optDouble("clinicLatitude", 0.0),
        clinicLongitude = o.optDouble("clinicLongitude", 0.0),
        clinicTimezone = o.optString("clinicTimezone", "UTC"),
        clinicCountryCode = o.optString("clinicCountryCode", "UZ"),
        requestedArrivalStart = o.optLong("requestedArrivalStart"),
        requestedArrivalEnd = o.optLong("requestedArrivalEnd"),
        status = VisitStatus.parse(o.optString("status")),
        responseMessage = o.optString("responseMessage"),
        acceptedArrivalStart = if (o.isNull("acceptedArrivalStart")) null else o.optLong("acceptedArrivalStart"),
        acceptedArrivalEnd = if (o.isNull("acceptedArrivalEnd")) null else o.optLong("acceptedArrivalEnd"),
        respondedAt = if (o.isNull("respondedAt")) null else o.optLong("respondedAt"),
        expiresAt = o.optLong("expiresAt"),
        createdAt = o.optLong("createdAt"),
        updatedAt = o.optLong("updatedAt"),
        queueWaitAvailable = o.optBoolean("queueWaitAvailable"),
        queueWaitMinutes = if (o.isNull("queueWaitMinutes")) null else o.optInt("queueWaitMinutes"),
        visitPassQrPayload = if (o.isNull("visitPassQrPayload")) null else o.optString("visitPassQrPayload"),
        patientNote = o.optString("patientNote", ""),
        lifecycleStatus = o.optString("lifecycleStatus", "")
    )
}
