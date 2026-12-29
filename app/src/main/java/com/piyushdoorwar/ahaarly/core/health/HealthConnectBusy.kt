package com.piyushdoorwar.ahaarly.core.health

/**
 * HC-22: Health Connect refused because of its own request limit or because it is updating. The entry is
 * fine and stays waiting; asking again at once would only be refused again.
 */
class HealthConnectBusy(cause: Throwable? = null) : IllegalStateException(MESSAGE, cause) {
    companion object {
        const val MESSAGE = "Health Connect is busy. Try again in a few minutes."
    }
}
