package io.github.thyselfapp.storage

/**
 * The only error the store throws. The message is the kind and nothing else, and the original exception is never
 * attached: SQLite's message can quote a value and the JSON library's quotes its input.
 */
class StorageException(val kind: Kind) : Exception("Storage failed: $kind") {
    enum class Kind { FULL, DAMAGED, NEWER, UNREADABLE, DRAFT_EXISTS, GONE, OTHER }
}
