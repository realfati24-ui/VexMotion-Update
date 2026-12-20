package com.vexmotion.renderer

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Sinkronisasi decoder dan GL: thread decoder memanggil [arm] sebelum merilis frame ke Surface,
 * lalu [await] sampai thread GL selesai memanggil updateTexImage dan memberi [signal].
 * Dengan begitu tiap frame benar-benar tampil sebelum frame berikutnya dilepas.
 */
internal class FrameGate {
    @Volatile private var latch = CountDownLatch(0)
    fun arm() { latch = CountDownLatch(1) }
    fun await() { latch.await(250, TimeUnit.MILLISECONDS) }
    fun signal() { latch.countDown() }
}
