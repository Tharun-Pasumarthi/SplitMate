package com.splitmate.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.splitmate.app.ui.addexpense.AddEditExpenseScreen
import com.splitmate.app.ui.expensedetail.ExpenseDetailScreen
import com.splitmate.app.ui.history.HistoryScreen
import com.splitmate.app.ui.history.StatusFilter
import com.splitmate.app.ui.home.HomeScreen
import com.splitmate.app.ui.paymenthistory.PaymentHistoryScreen
import com.splitmate.app.ui.paymentrequest.PaymentRequestScreen
import com.splitmate.app.ui.people.PeopleScreen
import com.splitmate.app.ui.persondetail.PersonDetailScreen
import com.splitmate.app.ui.settings.SettingsScreen
import com.splitmate.app.ui.theme.StitchPrimaryBright

sealed class TopLevelDestination(
    val routePattern: String,
    val baseRoute: String,
    val label: String,
    val icon: ImageVector
) {
    data object Home : TopLevelDestination("home", "home", "Home", Icons.Default.Home)
    data object History : TopLevelDestination("history?status={status}", "history", "History", Icons.Default.History)
    data object People : TopLevelDestination("people", "people", "People", Icons.Default.People)
    data object Settings : TopLevelDestination("settings", "settings", "Settings", Icons.Default.Settings)
}

object SplitMateRoutes {
    const val ADD_EDIT_EXPENSE = "add_expense?expenseId={expenseId}&presetType={presetType}&presetPersonId={presetPersonId}"
    const val EXPENSE_DETAIL = "expense_detail/{expenseId}?autoRemind={autoRemind}"
    const val PERSON_DETAIL = "person_detail/{personId}"
    const val PAYMENT_REQUEST = "payment_request/{expenseId}/{personId}"
    const val PAYMENT_HISTORY = "payment_history"

    fun addExpense(
        expenseId: Long? = null,
        presetType: String? = null,
        presetPersonId: Long? = null
    ): String {
        val idPart = expenseId ?: -1L
        val typePart = presetType.orEmpty()
        val personPart = presetPersonId ?: -1L
        return "add_expense?expenseId=$idPart&presetType=$typePart&presetPersonId=$personPart"
    }

    fun history(statusFilter: StatusFilter = StatusFilter.ALL): String {
        return "history?status=${statusFilter.name}"
    }

    fun expenseDetail(expenseId: Long, autoRemind: Boolean = false): String =
        "expense_detail/$expenseId?autoRemind=$autoRemind"
    fun personDetail(personId: Long): String = "person_detail/$personId"
    fun paymentRequest(expenseId: Long = -1L, personId: Long): String =
        "payment_request/$expenseId/$personId"
}

@Composable
fun SplitMateAppShell(
    deepLinkExpenseId: Long? = null,
    deepLinkOpenPending: Boolean = false,
    onConsumeDeepLink: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route

    LaunchedEffect(deepLinkExpenseId, deepLinkOpenPending) {
        when {
            deepLinkExpenseId != null && deepLinkExpenseId > 0L -> {
                navController.navigate(SplitMateRoutes.expenseDetail(deepLinkExpenseId)) {
                    launchSingleTop = true
                }
                onConsumeDeepLink()
            }
            deepLinkOpenPending -> {
                navController.navigate(SplitMateRoutes.history(StatusFilter.PENDING_OR_PARTIAL)) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                }
                onConsumeDeepLink()
            }
        }
    }

    val topLevelTabs = listOf(
        TopLevelDestination.Home,
        TopLevelDestination.History,
        TopLevelDestination.People,
        TopLevelDestination.Settings
    )

    val showBottomBar = topLevelTabs.any { tab ->
        currentDestination?.hierarchy?.any { it.route == tab.routePattern } == true
    }

    val showFab = showBottomBar && currentRoute != TopLevelDestination.Settings.routePattern

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    topLevelTabs.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == tab.routePattern
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(
                                    if (tab == TopLevelDestination.History) {
                                        SplitMateRoutes.history(StatusFilter.ALL)
                                    } else {
                                        tab.baseRoute
                                    }
                                ) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (showFab) {
                ExtendedFloatingActionButton(
                    onClick = { navController.navigate(SplitMateRoutes.addExpense()) },
                    shape = RoundedCornerShape(16.dp),
                    containerColor = StitchPrimaryBright,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("+ Add Expense") }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.Home.routePattern,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(TopLevelDestination.Home.routePattern) {
                HomeScreen(
                    onAddExpense = { navController.navigate(SplitMateRoutes.addExpense()) },
                    onViewHistory = {
                        navController.navigate(SplitMateRoutes.history(StatusFilter.ALL)) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                        }
                    },
                    onViewPendingPayments = {
                        navController.navigate(SplitMateRoutes.history(StatusFilter.PENDING_OR_PARTIAL)) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                        }
                    },
                    onOpenPeopleReminders = {
                        navController.navigate(TopLevelDestination.People.baseRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenPeopleTab = {
                        navController.navigate(TopLevelDestination.People.baseRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onExpenseClick = { expenseId ->
                        navController.navigate(SplitMateRoutes.expenseDetail(expenseId))
                    },
                    onPersonClick = { personId ->
                        navController.navigate(SplitMateRoutes.personDetail(personId))
                    }
                )
            }

            composable(
                route = TopLevelDestination.History.routePattern,
                arguments = listOf(
                    navArgument("status") {
                        type = NavType.StringType
                        defaultValue = StatusFilter.ALL.name
                    }
                )
            ) {
                HistoryScreen(
                    onExpenseClick = { expenseId ->
                        navController.navigate(SplitMateRoutes.expenseDetail(expenseId))
                    },
                    onAddExpense = {
                        navController.navigate(SplitMateRoutes.addExpense())
                    },
                    onOpenPaymentHistory = {
                        navController.navigate(SplitMateRoutes.PAYMENT_HISTORY)
                    }
                )
            }

            composable(TopLevelDestination.People.routePattern) {
                PeopleScreen(
                    onPersonClick = { personId ->
                        navController.navigate(SplitMateRoutes.personDetail(personId))
                    },
                    onRequestPayment = { personId ->
                        navController.navigate(SplitMateRoutes.paymentRequest(personId = personId))
                    },
                    onOpenSettings = {
                        navController.navigate(TopLevelDestination.Settings.baseRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(TopLevelDestination.Settings.routePattern) {
                SettingsScreen()
            }

            composable(
                route = SplitMateRoutes.ADD_EDIT_EXPENSE,
                arguments = listOf(
                    navArgument("expenseId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    },
                    navArgument("presetType") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("presetPersonId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    }
                )
            ) {
                AddEditExpenseScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { savedId, autoRemind ->
                        navController.popBackStack()
                        navController.navigate(SplitMateRoutes.expenseDetail(savedId, autoRemind))
                    }
                )
            }

            composable(
                route = SplitMateRoutes.EXPENSE_DETAIL,
                arguments = listOf(
                    navArgument("expenseId") { type = NavType.LongType },
                    navArgument("autoRemind") {
                        type = NavType.BoolType
                        defaultValue = false
                    }
                )
            ) {
                ExpenseDetailScreen(
                    onBack = { navController.popBackStack() },
                    onEditExpense = { expenseId ->
                        navController.navigate(SplitMateRoutes.addExpense(expenseId = expenseId))
                    },
                    onRequestPayment = { expenseId, personId ->
                        navController.navigate(SplitMateRoutes.paymentRequest(expenseId, personId))
                    },
                    onOpenPaymentHistory = {
                        navController.navigate(SplitMateRoutes.PAYMENT_HISTORY)
                    },
                    onOpenSettings = {
                        navController.navigate(TopLevelDestination.Settings.baseRoute) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                route = SplitMateRoutes.PERSON_DETAIL,
                arguments = listOf(
                    navArgument("personId") { type = NavType.LongType }
                )
            ) {
                PersonDetailScreen(
                    onBack = { navController.popBackStack() },
                    onExpenseClick = { expenseId ->
                        navController.navigate(SplitMateRoutes.expenseDetail(expenseId))
                    },
                    onRequestPayment = { personId ->
                        navController.navigate(SplitMateRoutes.paymentRequest(personId = personId))
                    },
                    onOpenSettings = {
                        navController.navigate(TopLevelDestination.Settings.baseRoute) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                route = SplitMateRoutes.PAYMENT_REQUEST,
                arguments = listOf(
                    navArgument("expenseId") { type = NavType.LongType },
                    navArgument("personId") { type = NavType.LongType }
                )
            ) {
                PaymentRequestScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = {
                        navController.navigate(TopLevelDestination.Settings.baseRoute) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(SplitMateRoutes.PAYMENT_HISTORY) {
                PaymentHistoryScreen(
                    onBack = { navController.popBackStack() },
                    onExpenseClick = { expenseId ->
                        navController.navigate(SplitMateRoutes.expenseDetail(expenseId))
                    }
                )
            }
        }
    }
}
