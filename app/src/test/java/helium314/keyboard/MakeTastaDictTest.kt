// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import helium314.keyboard.latin.makedict.DictIO
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Not a real test: compiles a wordlist (.combined) into a binary .dict with the app's own encoder.
 * Runs only when TASTA_DICT_IN and TASTA_DICT_OUT are set, e.g.
 * TASTA_DICT_IN=main_ro_tasta.combined TASTA_DICT_OUT=main_ro.dict ./gradlew testDebugNoMinifyUnitTest --tests '*MakeTastaDictTest*'
 */
@RunWith(RobolectricTestRunner::class)
class MakeTastaDictTest {
    @Test
    fun compileDictionary() {
        val input = System.getenv("TASTA_DICT_IN")
        val output = System.getenv("TASTA_DICT_OUT")
        assumeTrue(input != null && output != null)
        val dict = DictIO.readCombinedDictionary(input!!)
        DictIO.writeBinaryDictionary(output!!, dict)
        println("wrote ${File(output).length()} bytes to $output")
    }
}
