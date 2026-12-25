package com.example.abhijeet.bloodbank.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.example.abhijeet.bloodbank.ui.screens.*

@Composable
fun LifeShareNavHost(
    navController: NavHostController,
    startDestination: String = Screen.Splash.route
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 10 } },
        exitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 10 } },
        popEnterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { -it / 10 } },
        popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { it / 10 } }
    ) {
        composable(Screen.Splash.route) {
            SplashScreen(
                onNavigateToHome = {
                    navController.navigate(Screen.MainContainer.route) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onNavigateToLogin = {
                    navController.navigate(Screen.Login.route) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Screen.Login.route) {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(Screen.MainContainer.route) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onNavigateToSignUp = { navController.navigate(Screen.SignUp.route) },
                onNavigateToForgotPassword = { navController.navigate(Screen.ForgotPassword.route) }
            )
        }

        composable(Screen.SignUp.route) {
            SignUpScreen(
                onSignUpSuccess = {
                    navController.navigate(Screen.MainContainer.route) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onNavigateToLogin = { navController.popBackStack() }
            )
        }

        composable(Screen.ForgotPassword.route) {
            ForgotPasswordScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.MainContainer.route) {
            MainContainerScreen(
                onNavigateToEmergencyDetail = { id -> navController.navigate(Screen.EmergencyDetail.createRoute(id)) },
                onNavigateToChat = { id -> navController.navigate(Screen.EmergencyChat.createRoute(id)) },
                onNavigateToCreateEmergency = { navController.navigate(Screen.CreateEmergency.route) },
                onNavigateToNotifications = { navController.navigate(Screen.NotificationCenter.route) },
                onNavigateToHistory = { navController.navigate(Screen.DonationHistory.route) },
                onNavigateToCoordinator = { navController.navigate(Screen.CoordinatorVerification.route) },
                onNavigateToAdmin = { navController.navigate(Screen.AdminDashboard.route) },
                onNavigateToSettings = { navController.navigate(Screen.Setting.route) },
                onNavigateToUpdateProfile = { navController.navigate(Screen.UpdateProfile.route) },
                onNavigateToUpdatePassword = { navController.navigate(Screen.UpdatePassword.route) },
                onNavigateToFeedback = { navController.navigate(Screen.Feedback.route) },
                onNavigateToAbout = { navController.navigate(Screen.About.route) },
                onLogout = {
                    navController.navigate(Screen.Login.route) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(Screen.CreateEmergency.route) {
            CreateEmergencyScreen(
                onNavigateBack = { navController.popBackStack() },
                onEmergencyCreated = { createdId ->
                    navController.navigate(Screen.EmergencyDetail.createRoute(createdId)) {
                        popUpTo(Screen.CreateEmergency.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.UpdateProfile.route) {
            UpdateProfileScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.UpdatePassword.route) {
            UpdatePasswordScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.EmergencyDetail.route,
            arguments = listOf(navArgument("emergencyId") { type = NavType.StringType }),
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://emergency/{emergencyId}" },
                navDeepLink { uriPattern = "https://lifeshare-74c2.onrender.com/emergency/{emergencyId}" }
            )
        ) { backStackEntry ->
            val emergencyId = backStackEntry.arguments?.getString("emergencyId").orEmpty()
            EmergencyDetailScreen(
                emergencyId = emergencyId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToChat = { id -> navController.navigate(Screen.EmergencyChat.createRoute(id)) },
                onNavigateToTracking = { id -> navController.navigate(Screen.LiveDonorTracking.createRoute(id)) },
                onNavigateToCertificate = { id -> navController.navigate(Screen.DonationCertificate.createRoute(id)) }
            )
        }

        composable(
            route = Screen.EmergencyChat.route,
            arguments = listOf(navArgument("emergencyId") { type = NavType.StringType }),
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://chat?id={emergencyId}" },
                navDeepLink { uriPattern = "lifeshare://chat/{emergencyId}" }
            )
        ) { backStackEntry ->
            val emergencyId = backStackEntry.arguments?.getString("emergencyId").orEmpty()
            EmergencyChatScreen(
                emergencyId = emergencyId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToTracking = { id -> navController.navigate(Screen.LiveDonorTracking.createRoute(id)) }
            )
        }

        composable(
            route = Screen.LiveDonorTracking.route,
            arguments = listOf(navArgument("emergencyId") { type = NavType.StringType }),
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://track?id={emergencyId}" },
                navDeepLink { uriPattern = "lifeshare://tracking/{emergencyId}" }
            )
        ) { backStackEntry ->
            val emergencyId = backStackEntry.arguments?.getString("emergencyId").orEmpty()
            LiveDonorTrackingScreen(
                emergencyId = emergencyId,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToChat = { id -> navController.navigate(Screen.EmergencyChat.createRoute(id)) }
            )
        }

        composable(
            route = Screen.CoordinatorVerification.route,
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://coordinator" },
                navDeepLink { uriPattern = "https://lifeshare-74c2.onrender.com/coordinator" }
            )
        ) {
            CoordinatorVerificationScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToEmergencyDetail = { emId ->
                    navController.navigate(Screen.EmergencyDetail.createRoute(emId))
                },
                onNavigateToChat = { emId ->
                    navController.navigate(Screen.EmergencyChat.createRoute(emId))
                }
            )
        }

        composable(
            route = Screen.AdminDashboard.route,
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://admin" },
                navDeepLink { uriPattern = "https://lifeshare-74c2.onrender.com/admin" }
            )
        ) {
            AdminDashboardScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToEmergencyDetail = { emId ->
                    navController.navigate(Screen.EmergencyDetail.createRoute(emId))
                }
            )
        }

        composable(
            route = Screen.DonationHistory.route,
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://history" },
                navDeepLink { uriPattern = "https://lifeshare-74c2.onrender.com/history" }
            )
        ) {
            DonationHistoryScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToCertificate = { certId -> navController.navigate(Screen.DonationCertificate.createRoute(certId)) }
            )
        }

        composable(
            route = Screen.DonationCertificate.route,
            arguments = listOf(navArgument("certificateId") { type = NavType.StringType }),
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://certificate/{certificateId}" },
                navDeepLink { uriPattern = "https://lifeshare-74c2.onrender.com/certificate/{certificateId}" }
            )
        ) { backStackEntry ->
            val certId = backStackEntry.arguments?.getString("certificateId").orEmpty()
            DonationCertificateScreen(
                certificateId = certId,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.NotificationCenter.route,
            deepLinks = listOf(
                navDeepLink { uriPattern = "lifeshare://notifications" }
            )
        ) {
            NotificationCenterScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToEmergency = { id -> navController.navigate(Screen.EmergencyDetail.createRoute(id)) },
                onNavigateToTracking = { id -> navController.navigate(Screen.LiveDonorTracking.createRoute(id)) },
                onNavigateToChat = { id -> navController.navigate(Screen.EmergencyChat.createRoute(id)) },
                onNavigateToCertificate = { id -> navController.navigate(Screen.DonationCertificate.createRoute(id)) },
                onNavigateToHistory = { navController.navigate(Screen.DonationHistory.route) },
                onNavigateToCoordinator = { navController.navigate(Screen.CoordinatorVerification.route) }
            )
        }

        composable(Screen.Setting.route) {
            SettingScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToUpdatePassword = { navController.navigate(Screen.UpdatePassword.route) }
            )
        }

        composable(Screen.Feedback.route) {
            FeedbackScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.About.route) {
            AboutScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
