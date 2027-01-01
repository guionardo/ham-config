package org.hamconfig.config

data class ChannelChange(
    val before: RadioChannel?,
    val after: RadioChannel?,
) {
    val kind: Kind get() = when {
        before == null -> Kind.ADDED
        after == null -> Kind.DELETED
        before.location != after.location -> Kind.MOVED
        else -> Kind.MODIFIED
    }

    enum class Kind { ADDED, MODIFIED, MOVED, DELETED }
}

data class SettingChange(val before: RadioSettingField, val after: RadioSettingField)

data class ConfigurationDiff(
    val channels: List<ChannelChange>,
    val settings: List<SettingChange>,
) {
    companion object {
        fun between(original: RadioConfiguration?, candidate: RadioConfiguration): ConfigurationDiff? {
            if (original == null || original.model != candidate.model ||
                original.capabilities != candidate.capabilities
            ) return null
            val oldSettings = original.settings.associateBy { it.id }
            val newSettings = candidate.settings.associateBy { it.id }
            if (oldSettings.keys != newSettings.keys ||
                oldSettings.size != original.settings.size || newSettings.size != candidate.settings.size
            ) return null
            val settings = oldSettings.keys.sorted().mapNotNull { id ->
                val before = oldSettings.getValue(id)
                val after = newSettings.getValue(id)
                if (before.value == after.value) null else SettingChange(before, after)
            }

            val old = original.channelByLocation.toMutableMap()
            val new = candidate.channelByLocation.toMutableMap()
            if (old.size != original.channels.size || new.size != candidate.channels.size) return null
            val changes = mutableListOf<ChannelChange>()
            // A move requires an unambiguous, identical payload. Duplicates have no stable identity.
            val oldPayloads = original.channels.groupBy { it.copy(location = 0) }
            val newPayloads = candidate.channels.groupBy { it.copy(location = 0) }
            for ((payload, matches) in oldPayloads) {
                val before = matches.singleOrNull() ?: continue
                val after = newPayloads[payload]?.singleOrNull() ?: continue
                old.remove(before.location)
                new.remove(after.location)
                if (before.location != after.location) changes += ChannelChange(before, after)
            }
            for (slot in (old.keys + new.keys).sorted()) {
                val before = old[slot]
                val after = new[slot]
                if (before != after) changes += ChannelChange(before, after)
            }
            return ConfigurationDiff(
                changes.sortedBy { it.before?.location ?: it.after?.location },
                settings,
            )
        }
    }
}
