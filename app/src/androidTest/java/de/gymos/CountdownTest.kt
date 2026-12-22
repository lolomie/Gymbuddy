package de.gymos

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CountdownTest {
    @Test
    fun followsStoredDeadline() = runBlocking {
        val c = ApplicationProvider.getApplicationContext<Context>()
        Assume.assumeTrue(c.allowed())
        val db = Room.inMemoryDatabaseBuilder(c, GymDatabase::class.java).build()
        val manager = c.getSystemService(NotificationManager::class.java)
        val session = WorkoutSession("Pause", pause = System.currentTimeMillis() + 300000)
        fun current() = manager.activeNotifications.firstOrNull { it.id == 7401 }?.notification
        suspend fun checkTime(end: Long) {
            withTimeout(30000) { while (current()?.`when` != end) delay(200) }
            val n = requireNotNull(current())
            assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
            assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertTrue(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
            assertTrue(n.timeoutAfter > 0)
        }
        try {
            db.dao().save(NotificationSettings(extra = """{"ongoing":true}"""))
            db.dao().save(session)
            syncRest(c, db)
            checkTime(session.pause)
            syncRest(c, db, session.timer!!.generation, "extend")
            val updated = db.dao().liveSession()!!
            assertEquals(session.pause + 30000, updated.pause)
            checkTime(updated.pause)
            syncRest(c, db, updated.timer!!.generation, "stop")
            withTimeout(30000) { while (current() != null) delay(200) }
            assertNull(db.dao().liveSession()!!.timer)
        } finally {
            db.dao().save(session.copy(pause = 0))
            syncRest(c, db)
            db.close()
        }
    }
}
