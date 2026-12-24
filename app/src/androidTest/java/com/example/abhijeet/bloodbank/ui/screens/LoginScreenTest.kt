package com.example.abhijeet.bloodbank.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.abhijeet.bloodbank.ui.theme.LifeShareTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LoginScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun loginScreen_rendersCoreElements() {
        composeTestRule.setContent {
            LifeShareTheme {
                LoginScreen(
                    onLoginSuccess = {},
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Welcome to LifeShare").assertIsDisplayed()
        composeTestRule.onNodeWithText("Email or Mobile Number").assertIsDisplayed()
        composeTestRule.onNodeWithText("Password").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign In").assertIsDisplayed()
        composeTestRule.onNodeWithText("Forgot Password?").assertIsDisplayed()
    }

    @Test
    fun loginScreen_emptySubmitShowsValidationError() {
        composeTestRule.setContent {
            LifeShareTheme {
                LoginScreen(
                    onLoginSuccess = {},
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Sign In").performClick()
        composeTestRule.onNodeWithText("Please enter both credentials").assertIsDisplayed()
    }

    @Test
    fun loginScreen_forgotPasswordTriggersCallback() {
        var forgotClicked = false
        composeTestRule.setContent {
            LifeShareTheme {
                LoginScreen(
                    onLoginSuccess = {},
                    onNavigateToSignUp = {},
                    onNavigateToForgotPassword = { forgotClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Forgot Password?").performClick()
        assertTrue(forgotClicked)
    }
}
