package com.hewei.hzyjy.xunzhi.interview.application.rule.node;

import com.hewei.hzyjy.xunzhi.interview.application.rule.InterviewFollowUpRuleContext;
import com.yomahub.liteflow.annotation.LiteflowComponent;
import com.yomahub.liteflow.core.NodeComponent;


// If interview is completed, mark terminated as true
@LiteflowComponent("completedStateGuard")
public class CompletedStateGuardNode extends NodeComponent {

    @Override
    public void process() {
        InterviewFollowUpRuleContext context = getContextBean(InterviewFollowUpRuleContext.class);
        // Check if interview is completed
        if (context.isInterviewCompleted()) {

            context.markNoFollowUp("INTERVIEW_COMPLETED", "interview already completed");
        }
    }
}
