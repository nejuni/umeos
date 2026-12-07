package com.nejuni.umeos

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Serializes proto int64 values that protojson may emit as either JSON numbers or quoted strings. */
object FlexibleLongSerializer : KSerializer<Long> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("FlexibleLong", PrimitiveKind.LONG)
    override fun serialize(encoder: Encoder, value: Long) = encoder.encodeLong(value)
    override fun deserialize(decoder: Decoder): Long {
        val input = decoder as? JsonDecoder ?: return decoder.decodeLong()
        val elem = input.decodeJsonElement() as? JsonPrimitive ?: return 0L
        return elem.longOrNull ?: elem.content.toLongOrNull() ?: 0L
    }
}

@Serializable
data class StatusDetail(
    @SerialName("@type") val type: String = "",
    val reason: String? = null,
    val domain: String? = null,
    val metadata: Map<String, String> = emptyMap()
)

@Serializable
data class StatusEnvelope(
    val code: Int = 0,
    val message: String = "Request failed",
    val details: List<StatusDetail> = emptyList()
)

class MemosException(
    val httpCode: Int,
    val grpcCode: Int,
    val messageText: String,
    val details: List<StatusDetail> = emptyList(),
    val retryAfterSeconds: Long? = null
) : Exception(messageText.ifBlank { "HTTP $httpCode" }) {
    val quotaInfo: StatusDetail?
        get() = details.firstOrNull { it.reason == "QUOTA_EXCEEDED" }
    val managedConfigInfo: StatusDetail?
        get() = details.firstOrNull { it.reason == "MANAGED_BY_CONFIGURATION" }
}

// ---------------------------------------------------------------- Auth & Users

@Serializable
data class UserEnvelope(val user: User)

@Serializable
data class User(
    val name: String = "",
    val username: String = "",
    val displayName: String = "",
    val email: String = "",
    val avatarUrl: String = "",
    val description: String = "",
    val role: String = "USER",
    val state: String = "NORMAL",
    val createTime: String = "",
    val updateTime: String = ""
)

@Serializable
data class UserList(
    val users: List<User> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class SignInResponse(
    val user: User,
    val accessToken: String = "",
    val accessTokenExpireTime: String = ""
)

@Serializable
data class RefreshTokenResponse(
    val accessToken: String = "",
    val accessTokenExpireTime: String = ""
)

@Serializable
data class PersonalAccessToken(
    val name: String = "",
    val description: String = "",
    val createTime: String = "",
    val expireTime: String? = null,
    val lastUseTime: String? = null
)

@Serializable
data class PersonalAccessTokenList(
    val personalAccessTokens: List<PersonalAccessToken> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class CreatePersonalAccessTokenResponse(
    val personalAccessToken: PersonalAccessToken,
    val token: String = ""
)

@Serializable
data class LinkedIdentity(
    val name: String = "",
    val identityProvider: String = "",
    val externalUid: String = ""
)

@Serializable
data class LinkedIdentityList(
    val linkedIdentities: List<LinkedIdentity> = emptyList(),
    val nextPageToken: String = ""
)

// ---------------------------------------------------------------- Memos, Relations, Reactions, Shares, Views

@Serializable
data class MemoLocation(
    val placeholder: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0
)

@Serializable
data class MemoProperty(
    val title: String = "",
    val hasLink: Boolean = false,
    val hasCode: Boolean = false,
    val hasTaskList: Boolean = false,
    val hasIncompleteTasks: Boolean = false,
    val hasInlineImage: Boolean = false
)

@Serializable
data class MemoRef(
    val name: String = "",
    val snippet: String = ""
)

@Serializable
data class MemoRelation(
    val memo: MemoRef = MemoRef(),
    val relatedMemo: MemoRef = MemoRef(),
    val type: String = "REFERENCE"
)

@Serializable
data class MemoRelationList(
    val relations: List<MemoRelation> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class Reaction(
    val name: String = "",
    val creator: String = "",
    val reactionType: String = "",
    val createTime: String = ""
)

@Serializable
data class ReactionList(
    val reactions: List<Reaction> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class MemoShare(
    val name: String = "",
    val createTime: String = "",
    val expireTime: String? = null
) {
    val token: String get() = name.substringAfterLast('/')
}

@Serializable
data class MemoShareList(
    val memoShares: List<MemoShare> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class LinkMetadata(
    val url: String = "",
    val title: String = "",
    val description: String = "",
    val image: String = ""
)

@Serializable
data class BatchLinkMetadataResponse(
    val linkMetadata: List<LinkMetadata> = emptyList()
)

@Serializable
data class Memo(
    val name: String = "",
    val creator: String = "",
    val space: String? = null,
    val content: String = "",
    val location: MemoLocation? = null,
    val visibility: String = "PRIVATE",
    val state: String = "NORMAL",
    val pinned: Boolean = false,
    val attachments: List<Attachment> = emptyList(),
    val relations: List<MemoRelation> = emptyList(),
    val reactions: List<Reaction> = emptyList(),
    val parent: String = "",
    val tags: List<String> = emptyList(),
    val property: MemoProperty? = null,
    val snippet: String = "",
    val commentCount: Int = 0,
    val createTime: String = "",
    val updateTime: String = "",
    @Transient val offlineId: String? = null,
    @Transient val offlineOnly: Boolean = false,
    @Transient val neverSync: Boolean = false,
    @Transient val fromCache: Boolean = false,
    @Transient val hasConflict: Boolean = false,
    @Transient val conflictServerContent: String? = null
)

@Serializable
data class MemoList(
    val memos: List<Memo> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class MemoIcon(
    val lucide: String? = null,
    val emoji: String? = null
)

@Serializable
data class MemoView(
    val name: String = "",
    val title: String = "",
    val filter: String = "",
    val icon: MemoIcon? = null
)

@Serializable
data class MemoViewList(
    val memoViews: List<MemoView> = emptyList(),
    val nextPageToken: String = ""
)

// ---------------------------------------------------------------- Attachments

@Serializable
data class MotionMedia(
    val family: String = "",
    val role: String = "",
    val groupId: String = "",
    @Serializable(with = FlexibleLongSerializer::class) val presentationTimestampUs: Long = 0L,
    val hasEmbeddedVideo: Boolean = false
)

@Serializable
data class CaptureTime(
    val localDateTime: String = "",
    val utcOffset: String = ""
)

@Serializable
data class ExifLocation(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val altitudeMeters: Double? = null
)

@Serializable
data class PhotoMetadata(
    val captureTime: CaptureTime? = null,
    val location: ExifLocation? = null,
    val sourceExifOrientation: Int? = null,
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val lensModel: String? = null,
    val fNumber: Double? = null,
    val exposureTimeSeconds: Double? = null,
    val iso: Int? = null,
    val focalLengthMm: Double? = null
)

@Serializable
data class VideoMetadata(
    val durationSeconds: Double = 0.0
)

@Serializable
data class MediaMetadata(
    val width: Int = 0,
    val height: Int = 0,
    val photo: PhotoMetadata? = null,
    val video: VideoMetadata? = null
)

@Serializable
data class Attachment(
    val name: String = "",
    val creator: String = "",
    val filename: String = "attachment",
    val type: String = "application/octet-stream",
    val externalLink: String = "",
    val motionMedia: MotionMedia? = null,
    val mediaMetadata: MediaMetadata? = null,
    val memo: String = "",
    @Serializable(with = FlexibleLongSerializer::class) val size: Long = 0L,
    val createTime: String = ""
)

@Serializable
data class AttachmentList(
    val attachments: List<Attachment> = emptyList(),
    val nextPageToken: String = ""
)

enum class AttachmentKind {
    IMAGE, VIDEO, AUDIO, PDF, TEXT, ARCHIVE, CODE, SPREADSHEET, DOCUMENT, OTHER
}

fun Attachment.kind(): AttachmentKind {
    val mime = type.lowercase().substringBefore(';').trim()
    val ext = filename.substringAfterLast('.', "").lowercase()
    return when {
        mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif") -> AttachmentKind.IMAGE
        mime.startsWith("video/") || ext in setOf("mp4", "webm", "mkv", "mov", "m4v", "3gp", "avi") -> AttachmentKind.VIDEO
        mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "ogg", "oga", "opus", "wav", "flac", "aac") -> AttachmentKind.AUDIO
        mime == "application/pdf" || ext == "pdf" -> AttachmentKind.PDF
        mime.startsWith("text/x-") || mime == "application/json" || mime == "application/x-yaml" ||
            mime == "application/x-sh" || mime == "application/javascript" || mime == "application/xml" ||
            ext in setOf("kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "go", "rs", "c", "cpp", "h", "hpp", "sh", "bash", "json", "yaml", "yml", "toml", "xml", "sql", "html", "css") -> AttachmentKind.CODE
        mime.startsWith("text/") || ext in setOf("txt", "md", "markdown", "csv", "log", "ini", "conf") -> AttachmentKind.TEXT
        mime == "application/zip" || mime == "application/x-tar" || mime == "application/gzip" ||
            mime == "application/x-7z-compressed" || mime == "application/x-rar-compressed" ||
            ext in setOf("zip", "tar", "gz", "tgz", "7z", "rar", "xz", "bz2") -> AttachmentKind.ARCHIVE
        mime.contains("spreadsheet") || mime.contains("excel") || ext in setOf("xls", "xlsx", "ods") -> AttachmentKind.SPREADSHEET
        mime.contains("officedocument") || mime.contains("msword") || mime.contains("opendocument") ||
            ext in setOf("doc", "docx", "odt", "rtf", "ppt", "pptx", "odp") -> AttachmentKind.DOCUMENT
        else -> AttachmentKind.OTHER
    }
}

fun Attachment.isMotionPhoto(): Boolean = motionMedia != null

// ---------------------------------------------------------------- Spaces

@Serializable
data class Space(
    val name: String = "",
    val title: String = "",
    val description: String = "",
    val icon: MemoIcon? = null,
    val currentUserRole: String = "",
    val memberCount: Int = 0
)

@Serializable
data class SpaceList(
    val spaces: List<Space> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class SpaceMember(
    val name: String = "",
    val user: String = "",
    val role: String = "USER"
)

@Serializable
data class SpaceMemberList(
    val spaceMembers: List<SpaceMember> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class SpaceInvitation(
    val name: String = "",
    val invitee: String = "",
    val role: String = "USER",
    val space: Space? = null
)

@Serializable
data class SpaceInvitationList(
    val spaceInvitations: List<SpaceInvitation> = emptyList(),
    val nextPageToken: String = ""
)

// ---------------------------------------------------------------- User Settings, Stats, Usage, Notifications, Webhooks

@Serializable
data class GeneralUserSetting(
    val locale: String = "en",
    val memoVisibility: String = "PRIVATE",
    val theme: String = "default",
    val saveMediaMetadata: Boolean = true
)

@Serializable
data class ProtoColor(
    val red: Float = 0f,
    val green: Float = 0f,
    val blue: Float = 0f,
    val alpha: Float = 1f
)

@Serializable
data class TagMetadata(
    val backgroundColor: ProtoColor? = null,
    val blurContent: Boolean = false
)

@Serializable
data class TagsSetting(
    val tags: Map<String, TagMetadata> = emptyMap()
)

@Serializable
data class EditorUserSetting(
    val sourceMode: Boolean = false
)

@Serializable
data class UserSetting(
    val name: String = "",
    val generalSetting: GeneralUserSetting? = null,
    val tagsSetting: TagsSetting? = null,
    val editorSetting: EditorUserSetting? = null
)

@Serializable
data class UserSettingList(
    val userSettings: List<UserSetting> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class MemoTypeStats(
    val linkCount: Int = 0,
    val codeCount: Int = 0,
    val todoCount: Int = 0,
    val undoCount: Int = 0
)

@Serializable
data class UserStats(
    val name: String = "",
    val totalMemoCount: Int = 0,
    val memoTypeStats: MemoTypeStats = MemoTypeStats(),
    val tagCounts: Map<String, Int> = emptyMap(),
    val pinnedMemos: List<String> = emptyList(),
    val memoCreatedTimestamps: List<String> = emptyList(),
    val memoUpdatedTimestamps: List<String> = emptyList(),
    @Serializable(with = FlexibleLongSerializer::class) val attachmentStorageBytes: Long = 0L
)

@Serializable
data class UserStatsList(
    val userStats: List<UserStats> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class UsageLimits(
    @Serializable(with = FlexibleLongSerializer::class) val memoCount: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val memoContentBytes: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val storageBytes: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val uploadBytes: Long = 0L
)

@Serializable
data class UserUsage(
    val name: String = "",
    @Serializable(with = FlexibleLongSerializer::class) val memoCount: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val storageBytes: Long = 0L,
    val limits: UsageLimits = UsageLimits(),
    val limitIndex: Int = 0
)

@Serializable
data class MemoNotificationPayload(
    val memo: String = "",
    val relatedMemo: String = "",
    val memoSnippet: String = "",
    val relatedMemoSnippet: String = ""
)

@Serializable
data class SpaceInvitationPayload(
    val spaceInvitation: String = "",
    val space: Space? = null,
    val role: String = "USER",
    val state: String = "PENDING"
)

@Serializable
data class UserNotification(
    val name: String = "",
    val sender: String = "",
    val senderUser: User? = null,
    val type: String = "",
    val memoComment: MemoNotificationPayload? = null,
    val memoMention: MemoNotificationPayload? = null,
    val spaceInvitation: SpaceInvitationPayload? = null,
    val status: String = "UNREAD",
    val createTime: String = ""
)

@Serializable
data class UserNotificationList(
    val notifications: List<UserNotification> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class UserWebhook(
    val name: String = "",
    val displayName: String = "",
    val url: String = "",
    val signingSecretSet: Boolean = false,
    val createTime: String? = null,
    val updateTime: String? = null
)

@Serializable
data class UserWebhookList(
    val webhooks: List<UserWebhook> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class SigningSecretResponse(
    val signingSecret: String = ""
)

// ---------------------------------------------------------------- Import Memos

@Serializable
data class ImportWarning(
    val memoUid: String = "",
    val message: String = ""
)

@Serializable
data class ImportMemosPlan(
    val exportTime: String = "",
    val exporter: String = "",
    val generator: String = "",
    val memoCount: Int = 0,
    val attachmentCount: Int = 0,
    val new: Int = 0,
    val existing: Int = 0,
    val renamed: Int = 0,
    val warnings: List<ImportWarning> = emptyList()
)

@Serializable
data class ImportMemosReport(
    val created: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val warnings: List<ImportWarning> = emptyList(),
    val failures: List<ImportWarning> = emptyList()
)

@Serializable
data class ImportMemosResponse(
    val uploadId: String = "",
    @Serializable(with = FlexibleLongSerializer::class) val committedSize: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val maxChunkSize: Long = 0L,
    val plan: ImportMemosPlan? = null,
    val report: ImportMemosReport? = null
)

// ---------------------------------------------------------------- Instance, IDP, AI, SSE

@Serializable
data class InstanceChallenge(
    val provider: String = "",
    val siteKey: String = ""
)

@Serializable
data class InstanceProfile(
    val version: String = "",
    val commit: String = "",
    val demo: Boolean = false,
    val instanceUrl: String = "",
    val accessMode: String = "PRIVATE",
    val needsSetup: Boolean = false,
    val admin: User? = null,
    val challenge: InstanceChallenge? = null
)

@Serializable
data class CustomProfile(
    val title: String = "",
    val description: String = "",
    val logoUrl: String = ""
)

@Serializable
data class InstanceGeneralSetting(
    val customProfile: CustomProfile? = null,
    val disallowUserRegistration: Boolean = false,
    val disallowPasswordAuth: Boolean = false,
    val disallowChangeUsername: Boolean = false,
    val disallowChangeNickname: Boolean = false,
    val weekStartDayOffset: Int = 0
)

@Serializable
data class InstanceAccessSetting(
    val accessMode: String = "PRIVATE"
)

@Serializable
data class AIProvider(
    val id: String = "",
    val title: String = "",
    val type: String = "",
    val endpoint: String = "",
    val apiKeySet: Boolean = false,
    val apiKeyHint: String = ""
)

@Serializable
data class TranscriptionConfig(
    val providerId: String = "",
    val model: String = "",
    val language: String = "",
    val prompt: String = ""
)

@Serializable
data class InstanceAISetting(
    val providers: List<AIProvider> = emptyList(),
    val transcription: TranscriptionConfig? = null
)

@Serializable
data class EmailNotificationSetting(
    val enabled: Boolean = false,
    val smtpHost: String = "",
    val smtpPort: Int = 587,
    val smtpUsername: String = "",
    val smtpPassword: String = "",
    val fromEmail: String = "",
    val fromName: String = "",
    val replyTo: String = "",
    val useTls: Boolean = true,
    val useSsl: Boolean = false,
    val smtpPasswordSet: Boolean = false
)

@Serializable
data class InstanceNotificationSetting(
    val email: EmailNotificationSetting? = null
)

@Serializable
data class UsageLimitEntry(
    val users: List<String> = emptyList(),
    val allUsers: Boolean = false,
    @Serializable(with = FlexibleLongSerializer::class) val memoCount: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val memoContentBytes: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val storageBytes: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val uploadBytes: Long = 0L
)

@Serializable
data class InstanceUsageLimitsSetting(
    val entries: List<UsageLimitEntry> = emptyList()
)

@Serializable
data class InstanceSetting(
    val name: String = "",
    val generalSetting: InstanceGeneralSetting? = null,
    val tagsSetting: TagsSetting? = null,
    val aiSetting: InstanceAISetting? = null,
    val accessSetting: InstanceAccessSetting? = null,
    val notificationSetting: InstanceNotificationSetting? = null,
    val usageLimitsSetting: InstanceUsageLimitsSetting? = null
)

@Serializable
data class DatabaseStats(
    val driver: String = "",
    @Serializable(with = FlexibleLongSerializer::class) val sizeBytes: Long = -1L
)

@Serializable
data class InstanceStats(
    val database: DatabaseStats = DatabaseStats(),
    @Serializable(with = FlexibleLongSerializer::class) val localStorageBytes: Long = -1L,
    val generatedTime: String = ""
)

@Serializable
data class ManagedResource(
    val resource: String = "",
    val source: String = "",
    val managedFields: List<String> = emptyList(),
    val ignoredFields: List<String> = emptyList()
)

@Serializable
data class ConfigurationStatus(
    val serial: Int = 0,
    val configDigest: String = "",
    val appliedBy: String = "",
    val version: String = "",
    val managedResources: List<ManagedResource> = emptyList(),
    val applyTime: String = ""
)

@Serializable
data class OAuth2FieldMapping(
    val identifier: String = "",
    val displayName: String = "",
    val email: String = "",
    val avatarUrl: String = ""
)

@Serializable
data class OAuth2Config(
    val clientId: String = "",
    val authUrl: String = "",
    val tokenUrl: String = "",
    val userInfoUrl: String = "",
    val scopes: List<String> = emptyList(),
    val fieldMapping: OAuth2FieldMapping? = null
)

@Serializable
data class IdpConfig(
    val oauth2Config: OAuth2Config? = null
)

@Serializable
data class IdentityProvider(
    val name: String = "",
    val type: String = "OAUTH2",
    val title: String = "",
    val identifierFilter: String = "",
    val config: IdpConfig? = null
)

@Serializable
data class IdentityProviderList(
    val identityProviders: List<IdentityProvider> = emptyList(),
    val nextPageToken: String = ""
)

@Serializable
data class TranscribeResponse(
    val text: String = ""
)

@Serializable
data class SseEvent(
    val type: String = ""
)
