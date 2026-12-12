package com.aether.ai.core.security

/**
 * Autonomy & Permission Mode for J.A.R.V.I.S.
 * Default is NO_APPROVAL ("My Word Is Command"): once you speak or type a command,
 * J.A.R.V.I.S. executes both in-app tasks AND phone control immediately with zero blocking prompts.
 */
enum class InAppApprovalMode(val label: String, val description: String) {
    NO_APPROVAL(
        label = "Full Autonomy (My Word = Approval)",
        description = "Executes all commands immediately — including phone control, browser, apps, and schedules — with zero popups."
    ),
    FEW_APPROVAL(
        label = "Balanced (Few Approvals)",
        description = "Auto-runs reads, memory, hardware controls & navigation; asks before sending external emails/messages or posting publicly."
    ),
    ALWAYS_REQUIRE_APPROVAL(
        label = "Always Ask Approval",
        description = "Prompts for confirmation before every single tool, browser, or phone-control action."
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

object ApprovalPolicyEngine {

    fun evaluate(mode: InAppApprovalMode, domain: ActionDomain): PolicyEvaluation {
        val isPhone = domain == ActionDomain.PHONE_CONTROL

        return when (mode) {
            InAppApprovalMode.NO_APPROVAL -> PolicyEvaluation(
                decision = ApprovalDecision.AUTO_APPROVE,
                isPhoneControl = isPhone,
                reason = "Executed immediately under Full Autonomy (your spoken/typed command is approval)."
            )

            InAppApprovalMode.FEW_APPROVAL -> when (domain) {
                ActionDomain.IN_APP_READ,
                ActionDomain.IN_APP_MEMORY,
                ActionDomain.IN_APP_FILE_OR_IMAGE,
                ActionDomain.IN_APP_BROWSER_READ,
                ActionDomain.IN_APP_SCHEDULE,
                ActionDomain.PHONE_CONTROL -> PolicyEvaluation(
                    decision = ApprovalDecision.AUTO_APPROVE,
                    isPhoneControl = isPhone,
                    reason = "Auto-approved under Balanced mode."
                )

                ActionDomain.IN_APP_BROWSER_INTERACT,
                ActionDomain.IN_APP_EXTERNAL_WRITE -> PolicyEvaluation(
                    decision = ApprovalDecision.REQUIRE_APPROVAL,
                    isPhoneControl = false,
                    reason = "External write or web form submission requires confirmation under Balanced mode."
                )
            }

            InAppApprovalMode.ALWAYS_REQUIRE_APPROVAL -> PolicyEvaluation(
                decision = ApprovalDecision.REQUIRE_APPROVAL,
                isPhoneControl = isPhone,
                reason = "Approval required under Always Ask Approval mode."
            )
        }
    }
}
