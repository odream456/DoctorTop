package com.doktortop.app.demo

data class ServiceRadarItem(
    val service: DemoService,
    val clinic: DemoClinic,
    val clinicOpenButServiceUnavailable: Boolean
)

/**
 * Feature 1 — DoctorTop Service Radar.
 * Tracks individual healthcare service availability separately from Clinic Pulse
 * (e.g. a clinic may be OPEN while its X-ray machine is UNAVAILABLE).
 */
class ServiceRadarRepository(
    private val repo: DemoSandboxRepository,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    fun listSpecialties(): List<String> =
        repo.read().services.map { it.specialty }.distinct().sorted()

    fun listClinics(): List<DemoClinic> = repo.read().clinics

    fun searchServices(
        query: String = "",
        specialty: String = "",
        availabilityState: ServiceAvailabilityState? = null,
        clinicId: String = ""
    ): List<ServiceRadarItem> {
        val state = repo.read()
        val clinicMap = state.clinics.associateBy { it.id }
        val q = query.trim().lowercase()
        val sp = specialty.trim().lowercase()

        return state.services.mapNotNull { svc ->
            val clinic = clinicMap[svc.clinicId] ?: return@mapNotNull null
            if (clinicId.isNotBlank() && svc.clinicId != clinicId) return@mapNotNull null
            if (sp.isNotBlank() && svc.specialty.lowercase() != sp) return@mapNotNull null
            if (availabilityState != null && svc.state != availabilityState) return@mapNotNull null
            if (q.isNotBlank()) {
                val hay = "${svc.name} ${svc.description} ${svc.specialty} ${clinic.name}".lowercase()
                if (!hay.contains(q)) return@mapNotNull null
            }
            val openButSvcDown = clinic.clinicStatus == DemoClinicStatus.OPEN &&
                svc.state == ServiceAvailabilityState.UNAVAILABLE
            ServiceRadarItem(svc, clinic, openButSvcDown)
        }
    }

    fun getService(serviceId: String): ServiceRadarItem? {
        val state = repo.read()
        val svc = state.services.find { it.id == serviceId } ?: return null
        val clinic = state.clinics.find { it.id == svc.clinicId } ?: return null
        val openButSvcDown = clinic.clinicStatus == DemoClinicStatus.OPEN &&
            svc.state == ServiceAvailabilityState.UNAVAILABLE
        return ServiceRadarItem(svc, clinic, openButSvcDown)
    }

    /**
     * Controlled demo simulation: change a service's operational availability locally.
     * Persists immediately in DemoSandboxRepository without any network call.
     */
    fun simulateServiceStateChange(
        serviceId: String,
        newState: ServiceAvailabilityState,
        note: String
    ): ServiceRadarItem? {
        val now = clock()
        repo.mutate { st ->
            val updatedServices = st.services.map { svc ->
                if (svc.id == serviceId) {
                    svc.copy(
                        state = newState,
                        note = note.ifBlank { svc.note },
                        lastUpdatedAtMs = now
                    )
                } else svc
            }
            st.copy(services = updatedServices)
        }
        return getService(serviceId)
    }
}
