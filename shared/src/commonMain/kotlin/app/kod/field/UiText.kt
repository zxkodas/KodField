package app.kod.field

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * Text that is chosen in pure code but written in the phone's language only when it is shown: a
 * string resource plus its format arguments. An argument may itself be a [UiText] (a weekday name
 * inside a date, say). Pure functions return this so they stay free of platform code and are tested
 * by the resource key.
 */
class UiText(val res: StringResource, val args: List<Any> = emptyList()) {
    constructor(res: StringResource, vararg args: Any) : this(res, args.toList())

    override fun equals(other: Any?) =
        other is UiText && other.res.key == res.key && other.args == args

    override fun hashCode() = res.key.hashCode() * 31 + args.hashCode()

    override fun toString() = "UiText(${res.key}, $args)"
}

/** The text in the language of the screen. */
@Composable
fun UiText.get(): String = stringResource(res, *args.map { if (it is UiText) it.get() else it }.toTypedArray())

/** The text in the language of the phone, for code that isn't a composable (PDFs, notifications). */
suspend fun UiText.resolve(): String = getString(res, *args.map { if (it is UiText) it.resolve() else it }.toTypedArray())
