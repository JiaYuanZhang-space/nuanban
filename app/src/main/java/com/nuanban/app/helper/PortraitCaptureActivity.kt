package com.nuanban.app.helper

import com.journeyapps.barcodescanner.CaptureActivity

// 竖屏扫码界面（zxing 默认横屏，靠 manifest 里 screenOrientation=portrait 改竖屏）
class PortraitCaptureActivity : CaptureActivity()
