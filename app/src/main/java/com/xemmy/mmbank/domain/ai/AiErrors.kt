package com.xemmy.mmbank.domain.ai

import java.io.IOException

/**
 * What can go wrong when an AI server is asked (0.202.1). The message is for the error log and the AI
 * request log; what a person reads is worded by `aiErrorText`.
 */

/** The server answered with HTTP [code] instead of an answer. [serverWords] is its own reason, when it gave one. */
class AiServerException(message: String, val code: Int, val serverWords: String?) : IOException(message)

/** The server answered, but without any text to use. */
class AiNoAnswerException : IOException("AI response had no usable content")

/** The settings can't work as they are, so nothing was sent. */
class AiSetupException(message: String) : SecurityException(message)
