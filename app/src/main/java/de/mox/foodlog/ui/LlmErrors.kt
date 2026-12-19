package de.mox.foodlog.ui

import android.content.Context
import de.mox.foodlog.R
import de.mox.foodlog.data.llm.LlmException

fun LlmException.message(context: Context): String = when (this) {
    is LlmException.MissingKey -> context.getString(R.string.err_no_key)
    is LlmException.NoVision -> context.getString(R.string.err_no_vision)
    is LlmException.Unauthorized -> context.getString(R.string.err_unauthorized)
    is LlmException.NoCredits -> context.getString(R.string.err_no_credits)
    is LlmException.RateLimited -> context.getString(R.string.err_rate_limited)
    is LlmException.Network -> context.getString(R.string.err_network)
    is LlmException.Server -> context.getString(R.string.err_server, "$code")
    is LlmException.FoodSource -> context.getString(R.string.err_food_source, "$code")
    is LlmException.BadResponse -> context.getString(R.string.err_bad_response)
}
