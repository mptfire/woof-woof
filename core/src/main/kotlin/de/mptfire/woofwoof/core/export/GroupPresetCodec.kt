package de.mptfire.woofwoof.core.export

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Offline Group Preset ("App Stacks") codec — NIP-82 App Stack (kind:30267) compatible.
 * Lets users export/import named app collections as portable JSON via SAF.
 */
@Serializable
data class GroupPresetStack(
    val name: String,
    val packages: List<String>,
)

@Serializable
data class GroupPresetDocument(
    val schema: String = "woof-woof.app-stacks.v1",
    val stacks: List<GroupPresetStack>,
)

object GroupPresetCodec {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun encode(groupsByName: Map<String, List<String>>): String =
        json.encodeToString(
            GroupPresetDocument(
                stacks = groupsByName.entries
                    .sortedBy { it.key.lowercase() }
                    .map { (name, pkgs) -> GroupPresetStack(name, pkgs.sorted()) },
            )
        )

    fun decode(raw: String): Result<GroupPresetDocument> = runCatching {
        json.decodeFromString<GroupPresetDocument>(raw)
    }
}
