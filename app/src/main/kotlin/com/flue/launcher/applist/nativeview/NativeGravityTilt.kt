package com.flue.launcher.applist.nativeview

/**
 * 重力布局的倾斜状态（加速度传感器读出，归一化到 ±1）。
 *
 * x 正 = 设备向右倾，y 正 = 设备向下倾（屏幕坐标）。
 * 由 [NativeAppListView] 的加速度计监听器写入，布局管理器只读。
 */
internal object NativeGravityTilt {
    @Volatile
    var x: Float = 0f

    @Volatile
    var y: Float = 0f
}
