/**
 * Defines path rules for the top-level storage buckets:
 * - Shared storage: mainly for user message media/files (backup, sync, export).
 * - App-specific storage:
 *     - Internal storage: preferred on modern devices. Usually resides on the same volume as
 *       app-specific external storage (on built-in flash), while being more reliable and avoiding
 *       external-storage availability quirks.
 *     - External storage: accessible via MTP (when connected to a PC), but may be unavailable on
 *       legacy devices or edge conditions. Therefore, we choose internal storage.
 *
 * Basic rules:
 * - Shared storage:
 *     - Root URI: directory name contains app name; root marker file sits directly under root.
 *     - Managed user data sits under `$root/user/...`.
 * - Internal storage (persistent + cache):
 *     - Root URI: platform dependent, handled outside this policy.
 */
package top.fseasy.imlog.domain.policy.pathpolicy

import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.format.char
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import top.fseasy.imlog.domain.model.AppManagedPathModel
import top.fseasy.imlog.domain.model.InternalStorageRootSource
import top.fseasy.imlog.domain.policy.StaticNameSpec
import top.fseasy.imlog.domain.util.FilenameUtil
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Instant

/**
 * Thread-safe singleton policy for building app-managed relative paths and timestamped filenames.
 *
 * # File Hierarchy
 *
 * ## Internal Cache
 *
 * ```
 * Internal Cache/
 * └── $filename
 * ```
 *
 * ## Internal Persistent
 *
 * ```
 * Internal Persistent/
 * ├── avatar/
 * │   ├── topic/
 * │   │   └── $avatar_filename
 * │   └── user/
 * │       └── $avatar_filename
 * ├── thumbnail/
 * │   └── $yearMonth (yyyy-MM, e.g. `2026-09`)
 * │       └── $filename
 * └── draft/
 *     └── $filename
 * ```
 *
 * ## Shared Storage
 *
 * ```
 * Shared Storage/
 * ├── ${AppStaticName}.txt (root marker)
 * └── user/
 *     ├── message/
 *     │   └── $yearMonth (yyyy-MM, e.g. `2026-09`)
 *     │       └── $filename
 *     └── quarantine/
 *         └── $quarantine_filename
 * ```
 *
 * Should be provided as SingleTon
 */
class StoragePathPolicy {
  private val sharedStorageRootMarkerFilename = "${StaticNameSpec.APP_NAME}.txt"

  @OptIn(ExperimentalAtomicApi::class) private val timestampedFilenameSequence = AtomicLong(0L)

  /**
   * Marker file location directly under the shared storage root:
   * `$SHARED_STORAGE_ROOT/${AppStaticName}.txt` (sibling to the `user/` directory).
   */
  fun buildSharedStorageRootMarkerFilePath(): AppManagedPathModel.Shared =
      AppManagedPathModel.Shared(
          listOf(sharedStorageRootMarkerFilename),
      )

  /**
   * The dir that should be excluded from system media indexing - to prevent duplicated media in
   * system album.
   *
   * currently it's just the shared user root: `shared: user/`
   *
   * NOTE: we only return the dir, the specific flag file is platform dependent
   */
  fun buildMediaIndexingGuardDir(): AppManagedPathModel.Shared =
      AppManagedPathModel.Shared(listOf(USER_ROOT_DIR_NAME))

  /**
   * Adds a human-readable local date-time prefix to [originalFilename].
   *
   * Rule: `yyyyMMdd-HHmmss-SSS[-sequence].name.ext`
   *
   * NOTE: Receiving a tz because generating `filename` also needs a tz, it's best that parent holds
   * the current timezone to avoid mismatching between the filename-ing & path-generating
   *
   * @param includeSequence Add a five-digit sequence to distinguish names within this instance.
   * @param tz you can get by `= TimeZone.currentSystemDefault()`
   */
  fun buildUserFriendlyTimestampedFilename(
      originalFilename: String?,
      timestamp: Instant,
      tz: TimeZone,
      includeSequence: Boolean = false,
  ): String {
    val time = formatToDateTime(timestamp, tz)
    val prefix = if (includeSequence) "$time-${nextUniqueFilenameSegment()}" else time
    val filename =
        when {
          !originalFilename.isNullOrBlank() -> originalFilename
          includeSequence -> UNKNOWN_DISPLAY_NAME
          else -> "${nextUniqueFilenameSegment()}-$UNKNOWN_DISPLAY_NAME"
        }
    return FilenameUtil.addPrefix(prefix, filename)
  }

  /**
   * Adds an epoch-millis + zero-padded 5-digit sequence prefix to [originalFilename]. Used for
   * internal/cache files where uniqueness matters more than human readability.
   *
   * Rule: `${epochMillis}-${seq(00000..99999)}_${truncated_original_name}.${ext}`
   */
  fun buildTimestampedFilename(originalFilename: String?, timestamp: Instant): String {
    val filename = "${timestamp.toEpochMilliseconds()}-${nextUniqueFilenameSegment()}"
    return FilenameUtil.addPrefix(filename, originalFilename ?: UNKNOWN_DISPLAY_NAME)
  }

  /** `shared: user/quarantine/$filename` */
  fun buildQuarantinePath(filename: String): AppManagedPathModel.Shared {
    return AppManagedPathModel.Shared(
        listOf(USER_ROOT_DIR_NAME, SharedResourceName.Quarantine.value, filename),
    )
  }

  /** `internal-persistent: avatar/user/$filename` */
  fun buildUserAvatarStoragePath(
      filename: String,
  ): AppManagedPathModel.Internal =
      AppManagedPathModel.Internal(
          fullRelativePath =
              listOf(
                  InternalResourceName.Avatar.value,
                  AvatarTargetName.User.value,
                  filename,
              ),
          root = InternalStorageRootSource.Persistent,
      )

  /** `internal-persistent: avatar/topic/$filename` */
  fun buildTopicAvatarStoragePath(
      filename: String,
  ): AppManagedPathModel.Internal =
      AppManagedPathModel.Internal(
          fullRelativePath =
              listOf(
                  InternalResourceName.Avatar.value,
                  AvatarTargetName.Topic.value,
                  filename,
              ),
          root = InternalStorageRootSource.Persistent,
      )

  /**
   * Builds a draft file path (e.g. unsent message/voice draft).
   *
   * Rule: `internal-persistent: draft/$filename` (flat directory due to small item count).
   */
  fun buildDraftPath(
      filename: String,
  ): AppManagedPathModel.Internal =
      AppManagedPathModel.Internal(
          listOf(InternalResourceName.Draft.value, filename),
          InternalStorageRootSource.Persistent,
      )

  /**
   * Rule: `internal-persistent: temp/$filename`
   *
   * it located in App persistent, won't be cleaned by system.
   */
  fun buildAppTemporaryPath(
      filename: String,
  ): AppManagedPathModel.Internal =
      AppManagedPathModel.Internal(
          listOf(InternalResourceName.Temporary.value, filename),
          InternalStorageRootSource.Persistent,
      )

  /**
   * `internal-cache: $filename`
   *
   * lifetime will be controlled by the system.
   */
  fun buildSystemTemporaryPath(
      filename: String,
  ): AppManagedPathModel.Internal =
      AppManagedPathModel.Internal(
          listOf(filename),
          root = InternalStorageRootSource.Cache,
      )

  /**
   * `shared: user/message/$yearMonth/$filename`
   *
   * NOTE: Receiving a tz because generating `filename` also needs a tz, it's best that parent holds
   * the current timezone to avoid mismatching between the filename-ing & path-generating
   */
  fun buildMessageFilePath(
      filename: String,
      timestamp: Instant,
      tz: TimeZone,
  ): AppManagedPathModel.Shared =
      AppManagedPathModel.Shared(
          listOf(
              USER_ROOT_DIR_NAME,
              SharedResourceName.MessageFile.value,
              buildDatePartition(timestamp, tz),
              filename,
          ),
      )

  /** `internal-persistent: thumbnail/$yearMonth/$filename` */
  fun buildMessageThumbnailPath(
      filename: String,
      timestamp: Instant,
      tz: TimeZone,
  ): AppManagedPathModel.Internal =
      AppManagedPathModel.Internal(
          listOf(
              InternalResourceName.Thumbnail.value,
              buildDatePartition(timestamp, tz),
              filename,
          ),
          root = InternalStorageRootSource.Persistent,
      )

  /** Formats [timestamp] as `yyyyMMdd-HHmmss-SSS` in the given time zone. */
  private fun formatToDateTime(timestamp: Instant, tz: TimeZone): String {
    val offset = tz.offsetAt(timestamp)
    return timestamp.format(USER_FRIENDLY_TIME_FORMATTER, offset)
  }

  /**
   * Builds the monthly directory partition name for [timestamp] in the current system time zone.
   *
   * @param timestamp Point in time used to determine the local year-month.
   * @return ISO 8601 year-month string, e.g. `"2026-09"`.
   */
  private fun buildDatePartition(timestamp: Instant, tz: TimeZone): String {
    val date = timestamp.toLocalDateTime(tz).date
    return date.yearMonth.toString()
  }

  companion object {
    private val USER_FRIENDLY_TIME_FORMATTER = DateTimeComponents.Format {
      year()
      monthNumber()
      day()
      char('-')
      hour()
      minute()
      second()
      char('-')
      secondFraction(3)
    }

    const val USER_ROOT_DIR_NAME = "user"
  }

  @OptIn(ExperimentalAtomicApi::class)
  private fun nextUniqueFilenameSegment(): String {
    val rawSeq = timestampedFilenameSequence.incrementAndFetch()
    val seq =
        ((rawSeq % RANDOM_SEQUENCE_MODULUS) + RANDOM_SEQUENCE_MODULUS) % RANDOM_SEQUENCE_MODULUS
    return seq.toString().padStart(RANDOM_SEQUENCE_WIDTH, '0')
  }
}

private enum class SharedResourceName(val value: String) {
  MessageFile("message"),
  Quarantine("quarantine"),
}

private enum class InternalResourceName(val value: String) {
  Thumbnail("thumbnail"),
  Draft("draft"),
  Avatar("avatar"),
  Temporary("temp"),
}

private enum class AvatarTargetName(val value: String) {
  User("user"),
  Topic("topic"),
}

private const val RANDOM_SEQUENCE_WIDTH = 5
private const val RANDOM_SEQUENCE_MODULUS = 100_000L

private const val UNKNOWN_DISPLAY_NAME = "unknown_name"
