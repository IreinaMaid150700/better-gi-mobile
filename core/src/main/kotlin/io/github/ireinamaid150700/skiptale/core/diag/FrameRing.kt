package io.github.ireinamaid150700.skiptale.core.diag

import org.opencv.core.Mat

/**
 * Giữ [capacity] khung gần nhất cho file chẩn đoán. An toàn khi gọi từ nhiều luồng.
 * Khung trong vòng chưa che UID: phải qua [UidMask] trước khi rời khỏi điện thoại.
 */
class FrameRing(private val capacity: Int = 5) {
    private val frames = ArrayDeque<Mat>()

    init {
        require(capacity > 0) { "capacity must be positive: $capacity" }
    }

    /** Giữ luôn [frame] (không clone, người gọi không dùng hay giải phóng nó nữa); khung cũ nhất bị đẩy ra thì được giải phóng. */
    @Synchronized
    fun push(frame: Mat) {
        frames.addLast(frame)
        while (frames.size > capacity) frames.removeFirst().release()
    }

    /** Bản sao các khung đang giữ, cũ trước; người gọi giải phóng chúng. */
    @Synchronized
    fun snapshot(): List<Mat> = frames.map { it.clone() }

    /** Giải phóng mọi khung đang giữ. */
    @Synchronized
    fun clear() {
        frames.forEach { it.release() }
        frames.clear()
    }
}
