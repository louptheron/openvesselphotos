package org.openvesselphotos.domain.use_cases.public_api

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class GetVesselActivityUTests {
    @Test
    fun `portName Should make Global Fishing Watch's port names readable`() {
        assertThat(GetVesselActivity.portName("LE GUILVINEC", "fra-le-guilvinec")).isEqualTo("Le Guilvinec")
        assertThat(GetVesselActivity.portName("PORT-EN-BESSIN", "fra-port-en-bessin")).isEqualTo("Port-en-Bessin")
        assertThat(GetVesselActivity.portName("LES SABLES D'OLONNE", "x")).isEqualTo("Les Sables d'Olonne")
        // Without name: from the id
        assertThat(GetVesselActivity.portName("fra-lorient", "fra-lorient")).isEqualTo("Lorient")
    }
}
