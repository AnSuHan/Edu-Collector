package com.glorygem.educollector.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** 화면이 보는 읽기 전용 사본. */
data class Snapshot(
    val lectures: List<Lecture> = emptyList(),
    val replays: List<Replay> = emptyList(),
    val lastRun: RunResult? = null,
    val running: Boolean = false,
    val loaded: Boolean = false,
    val bootstrappedAt: Long = 0,
) {
    /** 첫 수집 이후 하루 안에 새로 본 강의. */
    fun isNew(e: Lecture, now: Long = System.currentTimeMillis()) =
        bootstrappedAt > 0 && e.firstSeen > bootstrappedAt && now - e.firstSeen < DAY_MS
}

/**
 * 기기 안 저장소(앱 전용 폴더의 store.json). 화면과 백그라운드 작업이 같은 프로세스에서 함께 쓴다.
 * 바꿀 때는 edit { } 안에서만 — 잠금으로 순서를 지키고, 끝나면 파일에 쓰고 화면에 새 사본을 내보낸다.
 * 네트워크 요청은 edit 밖에서 한다(잠금을 오래 잡지 않게).
 */
object Repo {
    private const val TAG = "Repo"
    private val mutex = Mutex()
    private var file: File? = null
    private var data = StoreData()
    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state.asStateFlow()

    @Volatile var running = false
        private set

    suspend fun init(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (file != null) return@withLock
            val f = File(context.applicationContext.filesDir, "store.json")
            data = try {
                if (f.exists()) StoreJson.read(f.readText()) else StoreData()
            } catch (e: Exception) {
                Log.w(TAG, "저장 파일을 읽지 못해 새로 시작합니다", e)
                StoreData()
            }
            file = f
            publish()
        }
    }

    suspend fun <T> edit(block: StoreData.() -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val r = data.block()
            save()
            publish()
            r
        }
    }

    suspend fun <T> read(block: StoreData.() -> T): T = mutex.withLock { data.block() }

    internal fun publish() {
        _state.value = Snapshot(
            lectures = data.events.values.map { it.copy() },
            replays = data.replays.values.map { it.copy() },
            lastRun = data.meta.lastRun,
            running = running,
            loaded = file != null,
            bootstrappedAt = data.meta.bootstrappedAt,
        )
    }

    internal fun markRunning(value: Boolean) {
        running = value
        _state.value = _state.value.copy(running = value)
    }

    /** 원자적 쓰기: 임시 파일에 쓰고 이름 바꾸기. */
    private fun save() {
        val f = file ?: return
        val tmp = File(f.parentFile, "${f.name}.tmp")
        tmp.writeText(StoreJson.write(data))
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }
}
