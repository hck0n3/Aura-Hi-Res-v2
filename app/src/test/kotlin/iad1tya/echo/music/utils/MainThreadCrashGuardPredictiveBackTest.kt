package iad1tya.echo.music.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the MainThreadCrashGuard swallow predicate for the predictive-back dispatcher race:
 * IllegalStateException("This input is not added to any dispatcher.") with a back-progress stack.
 */
class MainThreadCrashGuardPredictiveBackTest {

    private fun throwable(
        message: String = MainThreadCrashGuard.PREDICTIVE_BACK_DISPATCHER_MESSAGE,
        vararg frames: StackTraceElement,
    ): IllegalStateException =
        IllegalStateException(message).also { it.stackTrace = frames }

    private fun frame(className: String, methodName: String) =
        StackTraceElement(className, methodName, "Fake.java", 1)

    @Test
    fun matchesExactMessageWithOnBackProgressed() {
        val t = throwable(
            frames = arrayOf(
                frame(
                    "androidx.navigationevent.OnBackInvokedInput\$createOnBackAnimationCallback\$1",
                    "onBackProgressed",
                ),
            ),
        )
        with(MainThreadCrashGuard) {
            assertTrue(t.isSwallowablePredictiveBackDispatcherCrash())
        }
    }

    @Test
    fun matchesExactMessageWithWindowOnBackInvokedDispatcher() {
        val t = throwable(
            frames = arrayOf(
                frame(
                    "android.window.WindowOnBackInvokedDispatcher\$OnBackInvokedCallbackWrapper",
                    "onProgressUpdate",
                ),
            ),
        )
        with(MainThreadCrashGuard) {
            assertTrue(t.isSwallowablePredictiveBackDispatcherCrash())
        }
    }

    @Test
    fun matchesExactMessageWithBackProgressAnimator() {
        val t = throwable(
            frames = arrayOf(
                frame("android.window.BackProgressAnimator", "updateProgressValue"),
            ),
        )
        with(MainThreadCrashGuard) {
            assertTrue(t.isSwallowablePredictiveBackDispatcherCrash())
        }
    }

    @Test
    fun rejectsWrongMessage() {
        val t = throwable(
            message = "This input is not added to any dispatcher",
            frames = arrayOf(frame("android.window.BackProgressAnimator", "updateProgressValue")),
        )
        with(MainThreadCrashGuard) {
            assertFalse(t.isSwallowablePredictiveBackDispatcherCrash())
        }
    }

    @Test
    fun rejectsWrongType() {
        val t = RuntimeException(MainThreadCrashGuard.PREDICTIVE_BACK_DISPATCHER_MESSAGE)
        t.stackTrace = arrayOf(frame("android.window.BackProgressAnimator", "updateProgressValue"))
        with(MainThreadCrashGuard) {
            assertFalse(t.isSwallowablePredictiveBackDispatcherCrash())
        }
    }

    @Test
    fun rejectsUnrelatedStack() {
        val t = throwable(
            frames = arrayOf(frame("iad1tya.echo.music.ui.component.BottomSheetMenuKt", "invoke")),
        )
        with(MainThreadCrashGuard) {
            assertFalse(t.isSwallowablePredictiveBackDispatcherCrash())
        }
    }
}
