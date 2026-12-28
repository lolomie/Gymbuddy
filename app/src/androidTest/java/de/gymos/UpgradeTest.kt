package de.gymos

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*

class UpgradeTest {
    @Test
    fun activeTraining() = runBlocking {
        val mode = InstrumentationRegistry.getArguments().getString("upgrade")
        Assume.assumeTrue(mode in listOf("seed", "verify"))
        val c = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(c, GymDatabase::class.java, "upgrade-test-only.db").build()
        try {
            val dao = db.dao()
            if (mode == "seed") {
                val session =
                    WorkoutSession(
                        "Upgrade",
                        id = "upgrade",
                        pause = 1999999999000L,
                        timerId = "deadline",
                        timerStart = 1999999909000L,
                    )
                dao.save(session)
                val ex = catalog.first()
                dao.save(ex)
                val move = WorkoutSessionExercise(session.id, ex.id, 0, Target(), id = "move")
                dao.save(move)
                dao.save(WorkoutSet(move.id, 0, 62.5, 8, 2, confirmed = true, id = "row"))
            } else {
                val d = dao.read()
                Assert.assertEquals("upgrade", d.live?.id)
                Assert.assertEquals(1999999999000L, d.live?.pause)
                Assert.assertEquals("deadline", d.live?.timerId)
                Assert.assertEquals("row", d.sets.single().id)
                Assert.assertEquals(500.0, d.sets.volume(), 0.01)
            }
        } finally {
            db.close()
        }
    }
}
