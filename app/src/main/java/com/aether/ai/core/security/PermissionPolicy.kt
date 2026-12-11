package com.aether.ai.core.security

/**
 * Permission mode configured by the user for IN-APP assistant actions ONLY.
 * Phone Control actions are NEVER downgraded and ALWAYS require explicit approval.
 */
enum class InAppApprovalMode(val label: String, val description: String) {
    NO_APPROVAL(
        label = "No Approval",
        description = "Autonomous for all in-app work (browser, apps, files, schedules). Phone control STILL always requires approval."
    ),
    FEW_APPROVAL(
        label = "Few Approval",
        description = "Auto-runs safe reads, memory, files, images & browsing; asks before sending emails/messages or changing external apps. Phone control ALWAYS asks."
    ),
    ALWAYS_REQUIRE_APPROVAL(
        label = "Always Require Approval",
        description = "Asks for your confirmation before every single tool, integration, browser, and phone-control action."
    )
}

enum class ActionDomain {
    IN_APP_READ,
    IN_APP_MEMORY,
    IN_APP_FILE_OR_IMAGE,
    IN_APP_BROWSER_READ,
    IN_APP_BROWSER_INTERACT,
    IN_APP_SCHEDULE,
    IN_APP_EXTERNAL_WRITE,
    PHONE_CONTROL
}

enum class ApprovalDecision {
    AUTO_APPROVE,
    REQUIRE_APPROVAL
}

data class PolicyEvaluation(
    val decision: ApprovalDecision,
    val isPhoneControl: Boolean,
    val reason: String
)

/**
 * Hard-enforced safety policy engine.
 * Invariant: ActionDomain.PHONE_CONTROL ALWAYS returns ApprovalDecision.REQUIRE_APPROVAL
 * regardless of InAppApprovalMode.
 */
object ApprovalPolicyEngine {

    fun evaluate(mode: InAppApprovalMode, domain: ActionDomain): PolicyEvaluation {
        if (domain == ActionDomain.PHONE_CONTROL) {
            return PolicyEvaluation(
                decision = ApprovalDecision.REQUIRE_APPROVAL,
                isPhoneControl = true,
                reason = "Phone control always requires explicit user approval regardless of in-app permission mode."
            )
        }

        return when (mode) {
            InAppApprovalMode.NO_APPROVAL -> PolicyEvaluation(
                decision = ApprovalDecision.AUTO_APPROVE,
                isPhoneControl = false,
                reason = "Auto-approved under In-App No Approval mode."
            )

            InAppApprovalMode.FEW_APPROVAL -> when (domain) {
                ActionDomain.IN_APP_READ,
                ActionDomain.IN_APP_MEMORY,
                ActionDomain.IN_APP_FILE_OR_IMAGE,
                ActionDomain.IN_APP_BROWSER_READ,
                ActionDomain.IN_APP_SCHEDULE -> PolicyEvaluation(
                    decision = ApprovalDecision.AUTO_APPROVE,
                    isPhoneControl = false,
                    reason = "Safe in-app action auto-approved under Few Approval mode."
                )

                ActionDomain.IN_APP_BROWSER_INTERACT,
                ActionDomain.IN_APP_EXTERNAL_WRITE -> PolicyEvaluation(
                    decision = ApprovalDecision.REQUIRE_APPROVAL,
                    isPhoneControl = false,
                    reason = "External write or interactive web action requires approval under Few Approval mode."
                )

                ActionDomain.PHONE_CONTROL -> PolicyEvaluation(
                    decision = ApprovalDecision.REQUIRE_APPROVAL,
                    isPhoneControl = true,
                    reason = "Phone control always requires explicit approval."
                )
            }

            InAppApprovalMode.ALWAYS_REQUIRE_APPROVAL -> PolicyEvaluation(
                decision = ApprovalDecision.REQUIRE_APPROVAL,
                isPhoneControl = false,
                reason = "Approval required under Always Require Approval mode."
            )
        }
    }
}
