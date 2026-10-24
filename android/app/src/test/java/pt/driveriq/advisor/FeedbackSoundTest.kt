package pt.driveriq.advisor

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

/** Writes the three verdict sounds as WAV files (build/sons) so they can be heard on the PC. */
class FeedbackSoundTest {
    private fun wav(file: File, pcm: ShortArray, rate: Int = 22050) {
        file.parentFile.mkdirs()
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            val data = pcm.size * 2
            fun i32(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun i16(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            f.writeBytes("RIFF"); i32(36 + data); f.writeBytes("WAVEfmt "); i32(16); i16(1); i16(1); i32(rate); i32(rate * 2); i16(2); i16(16)
            f.writeBytes("data"); i32(data)
            for (s in pcm) i16(s.toInt())
        }
    }

    @Test
    fun writesTheThreeSounds() {
        for ((light, name) in listOf("verde" to "som-verde.wav", "amarelo" to "som-amarelo.wav", "vermelho" to "som-vermelho.wav")) {
            val pcm = Feedback.pcm(Feedback.melody(light))
            assertTrue(pcm.isNotEmpty())
            wav(File("build/sons/$name"), pcm)
        }
    }

    @Test
    fun theBigTripCallIsLongerLouderAndComesBeforeTheVerdictSound() {
        val call = Feedback.bigTripCall()
        assertTrue(call.sumOf { it.ms } > Feedback.melody("verde").sumOf { it.ms })
        assertTrue(call.filter { it.hz > 0 }.all { it.volume == 1.0 })
        val seq = Feedback.sequence("amarelo", big = true)
        assertTrue(seq.take(call.size) == call && seq.drop(call.size) == Feedback.melody("amarelo"))
        assertTrue(Feedback.sequence("amarelo", big = false) == Feedback.melody("amarelo"))
        wav(File("build/sons/som-viagem-grande-verde.wav"), Feedback.pcm(Feedback.sequence("verde", big = true)))
        wav(File("build/sons/som-viagem-grande-vermelho.wav"), Feedback.pcm(Feedback.sequence("vermelho", big = true)))
    }
}
