package com.abrar.motolog

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchIntentPolicyTest {

    @Test
    fun freshLaunch_handlesIntent() {
        assertTrue(LaunchIntentPolicy.shouldHandleOnCreate(isRecreated = false, intentFlags = 0))
        assertTrue(
            LaunchIntentPolicy.shouldHandleOnCreate(
                isRecreated = false,
                intentFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        )
    }

    @Test
    fun recreationAfterRotation_doesNotReplayNotificationIntent() {
        assertFalse(LaunchIntentPolicy.shouldHandleOnCreate(isRecreated = true, intentFlags = 0))
    }

    @Test
    fun relaunchFromRecents_doesNotReplayOriginalExtras() {
        assertFalse(
            LaunchIntentPolicy.shouldHandleOnCreate(
                isRecreated = false,
                intentFlags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
            )
        )
    }
}
