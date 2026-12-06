package com.burningdisk.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoxArtTest {

    private val gba = listOf(
        "Pokemon - Emerald Version (Japan)",
        "Pokemon - Emerald Version (USA, Europe) (Alternate)",
        "Pokemon - Emerald Version (USA, Europe)",
        "Pokemon - FireRed Version (USA, Europe)",
        "Pokemon - FireRed Version (USA, Europe) (Rev 1)",
        "Pokemon Pinball - Ruby & Sapphire (USA)",
        "Legend of Zelda, The - The Minish Cap (USA)",
        "Legend of Zelda, The - A Link to the Past & Four Swords (USA)",
    )

    @Test
    fun shortTitlesFindFullNamesAndPreferUsa() {
        assertEquals("Pokemon - Emerald Version (USA, Europe)", BoxArt.bestMatch("Pokemon Emerald", gba))
        assertEquals("Pokemon - Emerald Version (USA, Europe)", BoxArt.bestMatch("Pokémon Emerald (U)", gba))
    }

    @Test
    fun hackBaseNamesMatch() {
        // How the base ROM vault labels FireRed.
        assertEquals("Pokemon - FireRed Version (USA, Europe)", BoxArt.bestMatch("Pokémon FireRed (USA) v1.0", gba))
        assertEquals("Legend of Zelda, The - The Minish Cap (USA)", BoxArt.bestMatch("Zelda: The Minish Cap (USA)", gba))
    }

    @Test
    fun exactFileNamesMatch() {
        assertEquals("Pokemon - Emerald Version (USA, Europe)", BoxArt.bestMatch(Library.prettyTitle("Pokemon - Emerald Version (USA, Europe).gba"), gba))
    }

    @Test
    fun unrelatedTitlesDontMatch() {
        assertNull(BoxArt.bestMatch("Radical Red", gba))
        assertNull(BoxArt.bestMatch("", gba))
    }
}
