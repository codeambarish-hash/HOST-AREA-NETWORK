package com.example.optimization

/**
 * Defines step-by-step guided troubleshooting workflows that strictly distinguish
 * HAN-executed diagnostic checks from manual user actions and safe settings launches.
 */
object TroubleshootingWorkflowEngine {

    fun stepsFor(
        workflowType: TroubleshootingWorkflowType,
        bestLocationHint: String? = null
    ): List<WorkflowStepDefinition> = when (workflowType) {
        TroubleshootingWorkflowType.WIFI_NO_INTERNET -> listOf(
            WorkflowStepDefinition(
                index = 0,
                title = "Check Current Connectivity",
                instruction = "HAN records your active network baseline, internet validation status, and current signal.",
                kind = WorkflowStepKind.AUTO_CHECK
            ),
            WorkflowStepDefinition(
                index = 1,
                title = "Run Connectivity, DNS & HTTPS Check",
                instruction = "HAN checks internet validation, DNS lookup, and HTTPS reachability to pinpoint likely failure areas.",
                kind = WorkflowStepKind.AUTO_CHECK
            ),
            WorkflowStepDefinition(
                index = 2,
                title = "Open Wi-Fi Settings (Manual)",
                instruction = "Review your Wi-Fi connection, captive portal sign-in, or reconnect manually. Return to HAN when ready.",
                kind = WorkflowStepKind.SETTINGS_INTENT,
                optional = true,
                safeAction = SafeActionType.OPEN_WIFI_SETTINGS
            ),
            WorkflowStepDefinition(
                index = 3,
                title = "Confirm Router / Upstream Check",
                instruction = "If Wi-Fi still lacks internet, check whether other devices work or restart the router manually.",
                kind = WorkflowStepKind.USER_ACTION,
                optional = true
            ),
            WorkflowStepDefinition(
                index = 4,
                title = "Rerun Check & Compare Results",
                instruction = "HAN collects post-action measurements and compares them against your baseline.",
                kind = WorkflowStepKind.COMPARE_RESULT
            )
        )

        TroubleshootingWorkflowType.WEAK_WIFI -> listOf(
            WorkflowStepDefinition(
                index = 0,
                title = "Measure Current Wi-Fi RSSI Baseline",
                instruction = "HAN captures your real Wi-Fi signal strength (dBm), band, and latest diagnostic metrics.",
                kind = WorkflowStepKind.AUTO_CHECK
            ),
            WorkflowStepDefinition(
                index = 1,
                title = "Move Closer or Switch Band",
                instruction = buildString {
                    append("Move closer to the router or test another room/band manually.")
                    if (!bestLocationHint.isNullOrBlank()) {
                        append(" Best recorded place: $bestLocationHint.")
                    }
                },
                kind = WorkflowStepKind.USER_ACTION
            ),
            WorkflowStepDefinition(
                index = 2,
                title = "Optional: Open Wi-Fi Settings",
                instruction = "Open Android Wi-Fi settings if you want to switch between 2.4 GHz and 5 GHz SSIDs manually.",
                kind = WorkflowStepKind.SETTINGS_INTENT,
                optional = true,
                safeAction = SafeActionType.OPEN_WIFI_SETTINGS
            ),
            WorkflowStepDefinition(
                index = 3,
                title = "Measure Again & Compare",
                instruction = "HAN takes a fresh measurement and shows the actual dBm and latency delta.",
                kind = WorkflowStepKind.COMPARE_RESULT
            )
        )

        TroubleshootingWorkflowType.DNS_ISSUES -> listOf(
            WorkflowStepDefinition(
                index = 0,
                title = "Capture DNS Baseline",
                instruction = "HAN checks your current DNS lookup status and records baseline response timing.",
                kind = WorkflowStepKind.AUTO_CHECK
            ),
            WorkflowStepDefinition(
                index = 1,
                title = "Review DNS Change Trade-Offs",
                instruction = "Public DNS resolvers (such as Cloudflare 1.1.1.1 or Google 8.8.8.8) can improve reliability on slow ISP resolvers, though corporate/captive networks may require the default resolver.",
                kind = WorkflowStepKind.USER_ACTION,
                optional = true
            ),
            WorkflowStepDefinition(
                index = 2,
                title = "Open Network / Private DNS Settings",
                instruction = "Opens Android network settings so you can inspect or change Private DNS manually. HAN never edits DNS silently.",
                kind = WorkflowStepKind.SETTINGS_INTENT,
                optional = true,
                safeAction = SafeActionType.OPEN_PRIVATE_DNS_SETTINGS
            ),
            WorkflowStepDefinition(
                index = 3,
                title = "Rerun DNS Check & Compare",
                instruction = "HAN re-tests DNS lookup and compares before-and-after results.",
                kind = WorkflowStepKind.COMPARE_RESULT
            )
        )

        TroubleshootingWorkflowType.GENERAL_OPTIMIZATION -> listOf(
            WorkflowStepDefinition(
                index = 0,
                title = "Capture Baseline Measurements",
                instruction = "HAN records your current network type, signal strength, and recent latency/jitter metrics.",
                kind = WorkflowStepKind.AUTO_CHECK
            ),
            WorkflowStepDefinition(
                index = 1,
                title = "Reduce Congestion or Check Signal",
                instruction = "Pause large background downloads, move closer to the router, or check Wi-Fi channel overlap.",
                kind = WorkflowStepKind.USER_ACTION
            ),
            WorkflowStepDefinition(
                index = 2,
                title = "Optional: Review Network Settings",
                instruction = "Open Wi-Fi settings manually if you wish to reconnect or change networks.",
                kind = WorkflowStepKind.SETTINGS_INTENT,
                optional = true,
                safeAction = SafeActionType.OPEN_WIFI_SETTINGS
            ),
            WorkflowStepDefinition(
                index = 3,
                title = "Verify & Compare Performance",
                instruction = "HAN captures post-action telemetry and computes actual before-and-after differences.",
                kind = WorkflowStepKind.COMPARE_RESULT
            )
        )
    }

    fun startWorkflow(
        sessionId: Long,
        problem: DetectedNetworkProblem,
        workflowType: TroubleshootingWorkflowType,
        baseline: OptimizationMeasurementBaseline?,
        bestLocationHint: String? = null
    ): ActiveWorkflowState {
        val steps = stepsFor(workflowType, bestLocationHint)
        return ActiveWorkflowState(
            sessionId = sessionId,
            problemKey = problem.problemKey,
            problemType = problem.type,
            problemTitle = problem.title,
            workflowType = workflowType,
            steps = steps,
            currentStepIndex = 0,
            baseline = baseline
        )
    }

    fun resumeWorkflow(
        sessionId: Long,
        problemKey: String,
        problemType: ProblemType,
        problemTitle: String,
        workflowType: TroubleshootingWorkflowType,
        savedStepIndex: Int,
        bestLocationHint: String? = null
    ): ActiveWorkflowState {
        val steps = stepsFor(workflowType, bestLocationHint)
        val clamped = savedStepIndex.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
        val completed = (0 until clamped).toSet()
        return ActiveWorkflowState(
            sessionId = sessionId,
            problemKey = problemKey,
            problemType = problemType,
            problemTitle = problemTitle,
            workflowType = workflowType,
            steps = steps,
            currentStepIndex = clamped,
            completedSteps = completed
        )
    }

    fun advanceAfterComplete(
        state: ActiveWorkflowState,
        stepIndex: Int,
        note: String? = null,
        updatedBaseline: OptimizationMeasurementBaseline? = null,
        comparison: OptimizationComparisonResult? = null
    ): ActiveWorkflowState {
        val updatedNotes = if (!note.isNullOrBlank()) state.stepNotes + (stepIndex to note) else state.stepNotes
        val nextCompleted = state.completedSteps + stepIndex
        val nextIdx = (stepIndex + 1).coerceAtMost((state.steps.size - 1).coerceAtLeast(0))
        return state.copy(
            currentStepIndex = nextIdx,
            completedSteps = nextCompleted,
            stepNotes = updatedNotes,
            baseline = updatedBaseline ?: state.baseline,
            latestComparison = comparison ?: state.latestComparison,
            isRunningCheck = false,
            awaitingUserReturn = false
        )
    }

    fun advanceAfterSkip(state: ActiveWorkflowState, stepIndex: Int): ActiveWorkflowState {
        val nextSkipped = state.skippedSteps + stepIndex
        val nextIdx = (stepIndex + 1).coerceAtMost((state.steps.size - 1).coerceAtLeast(0))
        return state.copy(
            currentStepIndex = nextIdx,
            skippedSteps = nextSkipped,
            isRunningCheck = false,
            awaitingUserReturn = false
        )
    }
}
