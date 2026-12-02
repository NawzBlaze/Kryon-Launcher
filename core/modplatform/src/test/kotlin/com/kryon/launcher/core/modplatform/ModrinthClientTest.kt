package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModSearchQuery
import com.kryon.launcher.core.model.ResourceKind
import org.junit.Assert.assertTrue
import org.junit.Test

class ModrinthClientTest {

    @Test
    fun `builds expected Modrinth facets for Fabric 1_21_1 mod search`() {
        val client = ModrinthClient()
        val facets = client.buildFacetsJson(
            ModSearchQuery(
                query = "sodium",
                resourceKind = ResourceKind.MOD,
                minecraftVersion = "1.21.1",
                modLoader = ModLoader.FABRIC
            )
        )

        assertTrue(facets.contains("project_type:mod"))
        assertTrue(facets.contains("versions:1.21.1"))
        assertTrue(facets.contains("categories:fabric"))
    }
}
