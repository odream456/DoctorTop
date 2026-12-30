package com.doktortop.app.demo

import android.content.Context

/**
 * Authoritative local repository for the DoctorTop 5.1 Demo Sandbox.
 * - Completely isolated from production storage, production APIs, and production user accounts.
 * - Persists state into dedicated SQLite database (`doctortop_demo_sandbox_v51.db`) via DemoSqlitePersistenceStore,
 *   or an injectable InMemoryDemoKeyValueStore in JVM tests.
 * - Deterministic reset restores initial fixtures cleanly and idempotently without ever touching AppPrefs or network.
 */
class DemoSandboxRepository(
    private val store: DemoKeyValueStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()

    @Volatile
    private var cached: DemoSandboxState? = null

    fun read(): DemoSandboxState = synchronized(lock) {
        cached?.let { return it }
        val raw = store.readStateJson()
        val loaded = if (!raw.isNullOrBlank()) {
            try {
                DemoStateCodec.decode(raw)
            } catch (_: Exception) {
                createAndPersistInitial(clock())
            }
        } else {
            createAndPersistInitial(clock())
        }
        cached = loaded
        loaded
    }

    fun mutate(transform: (DemoSandboxState) -> DemoSandboxState): DemoSandboxState = synchronized(lock) {
        val current = read()
        val updated = transform(current)
        store.writeStateJson(DemoStateCodec.encode(updated))
        cached = updated
        updated
    }

    /**
     * Deterministic, idempotent reset of all demo data:
     * - Restores clinics, doctors, services, appointments, disruptions, Care Circle, Follow-up Loop, and Guided Demo progress.
     * - Never modifies production server URL, production JWT token, or production caches.
     * - Never invokes any network call.
     */
    fun resetDemoData(baseNowMs: Long = clock()): DemoSandboxState = synchronized(lock) {
        store.clear()
        val fresh = createAndPersistInitial(baseNowMs)
        cached = fresh
        fresh
    }

    private fun createAndPersistInitial(baseNowMs: Long): DemoSandboxState {
        val fresh = DemoFixtureProvider.createInitialState(baseNowMs)
        store.writeStateJson(DemoStateCodec.encode(fresh))
        return fresh
    }

    companion object {
        @Volatile
        private var instance: DemoSandboxRepository? = null

        fun get(context: Context): DemoSandboxRepository {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: DemoSandboxRepository(DemoSqlitePersistenceStore(context.applicationContext)).also {
                    instance = it
                }
            }
        }
    }
}
