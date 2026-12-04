package app.kod.field.push

import kotlinx.coroutines.flow.MutableStateFlow

/** Things the system asks the app to open, such as the job in a tapped notification. */
object OpenRequests {
    /** A job id to open. The main screen opens it and clears this. */
    val openJob = MutableStateFlow<String?>(null)
}
