package com.zane.workout.coredesignsystem

import androidx.compose.runtime.staticCompositionLocalOf

val LocalCoach = staticCompositionLocalOf<(String)->Unit> { {} }