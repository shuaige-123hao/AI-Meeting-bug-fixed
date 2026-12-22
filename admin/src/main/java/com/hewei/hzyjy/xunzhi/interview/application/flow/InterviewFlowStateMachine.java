package com.hewei.hzyjy.xunzhi.interview.application.flow;

import cn.hutool.core.util.StrUtil;
import com.hewei.hzyjy.xunzhi.interview.service.InterviewQuestionCacheService;
import com.hewei.hzyjy.xunzhi.interview.service.model.InterviewFlowState;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class InterviewFlowStateMachine {
//状态机
    private static final Map<InterviewFlowStatus, Set<InterviewFlowStatus>> LEGAL_TRANSITIONS = new EnumMap<>(InterviewFlowStatus.class);
//初始化后，可以问新题，也可以结束
    static {
        LEGAL_TRANSITIONS.put(InterviewFlowStatus.INIT, EnumSet.of(InterviewFlowStatus.ASKING, InterviewFlowStatus.COMPLETED));
        //问新题后，可以评价，可以跟进，也可以结束
        LEGAL_TRANSITIONS.put(InterviewFlowStatus.ASKING, EnumSet.of(
                InterviewFlowStatus.EVALUATING,
                InterviewFlowStatus.FOLLOW_UP,
                InterviewFlowStatus.COMPLETED
        ));
        //评价后，可以问新题，可以跟进，也可以结束
        LEGAL_TRANSITIONS.put(InterviewFlowStatus.EVALUATING, EnumSet.of(
                InterviewFlowStatus.ASKING,
                InterviewFlowStatus.FOLLOW_UP,
                InterviewFlowStatus.COMPLETED
        ));
        //跟进后，可以评价，可以问新题，也可以结束
        LEGAL_TRANSITIONS.put(InterviewFlowStatus.FOLLOW_UP, EnumSet.of(
                InterviewFlowStatus.EVALUATING,
                InterviewFlowStatus.ASKING,
                InterviewFlowStatus.COMPLETED
        ));
        //结束后只能结束
        LEGAL_TRANSITIONS.put(InterviewFlowStatus.COMPLETED, EnumSet.noneOf(InterviewFlowStatus.class));
    }

    private final InterviewQuestionCacheService interviewQuestionCacheService;

    public InterviewFlowState ensureInitialized(String sessionId, int totalQuestions) {
        if (StrUtil.isBlank(sessionId) || totalQuestions <= 0) {
            return null;
        }
        InterviewFlowState state = interviewQuestionCacheService.getInterviewFlow(sessionId);
        if (state != null) {
            return state;
        }
        interviewQuestionCacheService.initInterviewFlow(sessionId, totalQuestions);
        return interviewQuestionCacheService.getInterviewFlow(sessionId);
    }

    public InterviewFlowState current(String sessionId) {
        if (StrUtil.isBlank(sessionId)) {
            return null;
        }
        return interviewQuestionCacheService.getInterviewFlow(sessionId);
    }

    public boolean isCompleted(InterviewFlowState state) {
        return toStatus(state) == InterviewFlowStatus.COMPLETED;
    }

    public boolean isOutOfRange(InterviewFlowState state) {
        if (state == null) {
            return false;
        }
        Integer totalQuestions = state.getTotalQuestions();
        Integer currentIndex = state.getCurrentIndex();
        return totalQuestions != null && totalQuestions > 0
                && currentIndex != null && currentIndex >= totalQuestions;
    }

    public String currentQuestionNumber(InterviewFlowState state) {
        if (state == null || isOutOfRange(state)) {
            return null;
        }
        if (StrUtil.isNotBlank(state.getCurrentQuestionNumber())) {
            return state.getCurrentQuestionNumber().trim();
        }
        int currentIndex = state.getCurrentIndex() == null ? 0 : Math.max(0, state.getCurrentIndex());
        return String.valueOf(currentIndex + 1);
    }

    public InterviewFlowState moveToEvaluating(String sessionId) {
        return transitionStatus(sessionId, InterviewFlowStatus.EVALUATING);
    }

    public InterviewFlowState moveToFollowUp(String sessionId) {
        return transitionStatus(sessionId, InterviewFlowStatus.FOLLOW_UP);
    }

    public InterviewFlowState startFollowUpQuestion(String sessionId, String questionNumber) {
        InterviewFlowState currentState = current(sessionId);
        if (currentState == null) {
            return null;
        }
        InterviewFlowStatus currentStatus = toStatus(currentState);
        if (!isLegalTransition(currentStatus, InterviewFlowStatus.FOLLOW_UP)
                && currentStatus != InterviewFlowStatus.FOLLOW_UP) {
            throw illegalTransition(currentStatus, InterviewFlowStatus.FOLLOW_UP);
        }
        return interviewQuestionCacheService.startFollowUpQuestion(sessionId, questionNumber);
    }

    public InterviewFlowState markCompleted(String sessionId) {
        InterviewFlowState currentState = current(sessionId);
        if (currentState == null || isCompleted(currentState)) {
            return currentState;
        }
        if (!isLegalTransition(toStatus(currentState), InterviewFlowStatus.COMPLETED)) {
            throw illegalTransition(toStatus(currentState), InterviewFlowStatus.COMPLETED);
        }
        return interviewQuestionCacheService.markInterviewCompleted(sessionId);
    }

    public InterviewFlowState advanceMainQuestion(String sessionId) {
        InterviewFlowState currentState = current(sessionId);
        if (currentState == null) {
            return null;
        }
        InterviewFlowStatus currentStatus = toStatus(currentState);
        if (currentStatus != InterviewFlowStatus.EVALUATING
                && currentStatus != InterviewFlowStatus.FOLLOW_UP
                && currentStatus != InterviewFlowStatus.ASKING) {
            throw illegalTransition(currentStatus, InterviewFlowStatus.ASKING);
        }

        InterviewFlowState next = interviewQuestionCacheService.advanceToNextQuestion(sessionId);
        if (next == null) {
            return null;
        }
        if (isOutOfRange(next)) {
            return markCompleted(sessionId);
        }
        return next;
    }

    //status转变规则
    private InterviewFlowState transitionStatus(String sessionId, InterviewFlowStatus targetStatus) {
        InterviewFlowState currentState = current(sessionId);
        if (currentState == null || targetStatus == null) {
            return currentState;
        }

        InterviewFlowStatus sourceStatus = toStatus(currentState);
        //如果当前已经是 EVALUATING，再次调用：
        //moveToEvaluating(sessionId)
        //直接返回当前状态，不报错。
        //为什么重要？
        //因为 AI 评分失败后，flow 可能停留在 EVALUATING。客户端重试时，第 7 步再次调用：
        //interviewFlowStateMachine.moveToEvaluating(sessionId);
        //如果同状态转移直接报错，那么重试会失败。允许同状态直接返回，可以支持重试。
        if (sourceStatus == targetStatus) {
            return currentState;
        }
        if (!isLegalTransition(sourceStatus, targetStatus)) {
            throw illegalTransition(sourceStatus, targetStatus);
        }
        interviewQuestionCacheService.updateInterviewFlowStatus(sessionId, targetStatus.name());
        return current(sessionId);
    }

    private boolean isLegalTransition(InterviewFlowStatus sourceStatus, InterviewFlowStatus targetStatus) {
        if (sourceStatus == null || targetStatus == null) {
            return false;
        }
        Set<InterviewFlowStatus> allowed = LEGAL_TRANSITIONS.get(sourceStatus);
        return allowed != null && allowed.contains(targetStatus);
    }

    private InterviewFlowStatus toStatus(InterviewFlowState state) {
        return InterviewFlowStatus.from(state == null ? null : state.getStatus());
    }

    private IllegalStateException illegalTransition(InterviewFlowStatus sourceStatus, InterviewFlowStatus targetStatus) {
        return new IllegalStateException("illegal interview flow transition: " + sourceStatus + " -> " + targetStatus);
    }
}
