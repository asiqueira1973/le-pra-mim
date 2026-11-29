package com.dablab.lepramim.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import com.dablab.lepramim.app.AppServices

/** Contêiner de serviços disponível para todas as telas. */
val LocalServices = staticCompositionLocalOf<AppServices> { error("AppServices não fornecido") }
