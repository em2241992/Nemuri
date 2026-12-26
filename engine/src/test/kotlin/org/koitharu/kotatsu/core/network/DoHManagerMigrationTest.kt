package org.koitharu.kotatsu.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DoHManagerMigrationTest {

	@Test
	fun mullvadRoutesToQuad9WithoutLegacyHost() {
		val mullvadSpec = DoHManager.resolveEndpointSpec(DoHProvider.MULLVAD)
		val quad9Spec = DoHManager.resolveEndpointSpec(DoHProvider.QUAD9)

		assertNotNull(mullvadSpec)
		assertEquals(quad9Spec, mullvadSpec)
		assertFalse(mullvadSpec!!.url.contains("mullvad", ignoreCase = true))
		assertNull(DoHManager.resolveEndpointSpec(DoHProvider.NONE))
	}
}
