package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.MovieSegmentDao
import com.example.data.local.MovieSegmentRepository
import com.example.data.local.SegmentProcessingStatus
import com.example.data.local.SegmentStatusConverters
import com.example.model.ScenePart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MovieSegmentDaoTest {

  private lateinit var db: AppDatabase
  private lateinit var dao: MovieSegmentDao
  private lateinit var repo: MovieSegmentRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    dao = db.movieSegmentDao()
    repo = MovieSegmentRepository(dao)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `segment status converters round-trip expected string values`() {
    val converters = SegmentStatusConverters()
    assertEquals("pending", converters.fromStatus(SegmentProcessingStatus.PENDING))
    assertEquals("extracting audio", converters.fromStatus(SegmentProcessingStatus.EXTRACTING_AUDIO))
    assertEquals("translating", converters.fromStatus(SegmentProcessingStatus.TRANSLATING))
    assertEquals("dubbing", converters.fromStatus(SegmentProcessingStatus.DUBBING))
    assertEquals("completed", converters.fromStatus(SegmentProcessingStatus.COMPLETED))
    assertEquals("failed", converters.fromStatus(SegmentProcessingStatus.FAILED))

    assertEquals(SegmentProcessingStatus.EXTRACTING_AUDIO, converters.toStatus("Extracting Audio"))
    assertEquals(SegmentProcessingStatus.TRANSLATING, converters.toStatus("translating"))
    assertEquals(SegmentProcessingStatus.PENDING, converters.toStatus("unknown_state"))
  }

  @Test
  fun `dao and repository track segment lifecycle and compute live dashboard summary`() = runBlocking {
    val projectKey = "content://media/video/movie_01.mp4"
    val scenes = listOf(
      ScenePart(id = 1, startSec = 0L, endSec = 20L),
      ScenePart(id = 2, startSec = 20L, endSec = 40L),
      ScenePart(id = 3, startSec = 40L, endSec = 58L)
    )

    repo.syncProjectSegments(
      projectKey = projectKey,
      movieTitle = "Action Movie.mp4",
      scenes = scenes,
      resetExistingStatus = true
    )

    val initial = repo.observeSegments(projectKey).first()
    assertEquals(3, initial.size)
    assertTrue(initial.all { it.status == SegmentProcessingStatus.PENDING })
    assertEquals(0, repo.observeDashboardSummary(projectKey).first().overallProgressPercent)

    repo.updateSegmentStatus(
      projectKey = projectKey,
      partNumber = 1,
      status = SegmentProcessingStatus.COMPLETED,
      progressPercent = 100,
      stageMessage = "Dubbed MP4 ready (1.20 MB)"
    )
    repo.updateSegmentStatus(
      projectKey = projectKey,
      partNumber = 2,
      status = SegmentProcessingStatus.DUBBING,
      progressPercent = 50,
      stageMessage = "Rendering dubbed MP4 (50%)..."
    )
    repo.updateSegmentStatus(
      projectKey = projectKey,
      partNumber = 3,
      status = SegmentProcessingStatus.EXTRACTING_AUDIO,
      progressPercent = 25,
      stageMessage = "Extracting 16kHz audio track..."
    )

    val counts = dao.observeStatusCounts(projectKey).first().associate { it.status to it.count }
    assertEquals(1, counts[SegmentProcessingStatus.COMPLETED])
    assertEquals(1, counts[SegmentProcessingStatus.DUBBING])
    assertEquals(1, counts[SegmentProcessingStatus.EXTRACTING_AUDIO])

    val summary = repo.observeDashboardSummary(projectKey).first()
    assertEquals(3, summary.totalCount)
    assertEquals(1, summary.completedCount)
    assertEquals(1, summary.dubbingCount)
    assertEquals(1, summary.extractingAudioCount)
    assertEquals(2, summary.activeCount)
    assertTrue("Weighted progress (${summary.overallProgressPercent}%) should reflect mixed stages", summary.overallProgressPercent in 60..80)

    repo.updateBatchStatus(
      projectKey = projectKey,
      partNumbers = listOf(2, 3),
      status = SegmentProcessingStatus.TRANSLATING,
      progressPercent = 55,
      stageMessage = "Translating batch..."
    )
    val afterBatch = repo.observeDashboardSummary(projectKey).first()
    assertEquals(2, afterBatch.translatingCount)
    assertEquals(1, afterBatch.completedCount)

    repo.clearProject(projectKey)
    assertEquals(0, dao.observeTotalCount(projectKey).first())
  }
}
