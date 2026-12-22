package io.github.ireinamaid150700.skiptale.core.vision

import io.github.ireinamaid150700.skiptale.core.geometry.Box

/** Vùng tìm kiếm (ROI) trên khung chuẩn hóa [w] × [h], tính bằng số nguyên. */
object Rois {
    /** Vùng tìm ảnh mẫu `talk_indicator`: góc trên trái, `w/3` × `h/8`. */
    fun talkIndicator(w: Int, h: Int): Box = Box(0, 0, w / 3, h / 8)

    /** Vùng tìm lựa chọn: từ `w/2` đến `w − w/6`, từ `h/12` đến `h − 10`. */
    fun options(w: Int, h: Int): Box = Box(w / 2, h / 12, w - w / 2 - w / 6, h - h / 12 - 10)

    /** Dải giữa màn hình, cao `h/3`, dùng để nhận màn đen. */
    fun blackBand(w: Int, h: Int): Box = Box(0, h / 3, w, h / 3)

    /** Vùng tìm vật nhặt bên phải màn hình: từ `0.57w` đến `0.78w`, từ `0.34h` đến `0.72h`. */
    fun pickup(w: Int, h: Int): Box {
        val x = (w * 0.57).toInt()
        val y = (h * 0.34).toInt()
        return Box(x, y, (w * 0.78).toInt() - x, (h * 0.72).toInt() - y)
    }
}
