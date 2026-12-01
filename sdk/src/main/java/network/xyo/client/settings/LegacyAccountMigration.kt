package network.xyo.client.settings

/** Implement on SDK settings to identify an untagged legacy key by its known signing address. */
interface LegacyAccountMigration {
    val expectedLegacySignerAddress: String
}
