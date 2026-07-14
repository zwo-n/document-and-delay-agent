package com.customs.ai.agent;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 워크플로우 진행 상태 (인메모리). sessionId는 Project.projectId를 그대로 재사용한다.
 * 결과 데이터(생성된 문서, 검증 이슈, 예측 등)는 기존 DynamoDB 테이블(Projects/Documents/Predictions)에
 * 저장되므로, 여기서는 "지금 몇 단계인지"와 "수정 이력" 같은 워크플로우 진행 메타데이터만 들고 있는다.
 * 서버 재시작 시 소실되지만, 결과 자체는 DynamoDB에서 재조회 가능하다.
 */
@Getter
@Setter
public class WorkflowSession {

    public enum Step {
        BASIC_INFO, DOCUMENT_REVIEW, AWAITING_DECISION, PREDICTION, FINAL_REPORT
    }

    private final String sessionId;
    private volatile Step currentStep = Step.BASIC_INFO;
    private final List<String> revisionHistory = new CopyOnWriteArrayList<>();

    public WorkflowSession(String sessionId) {
        this.sessionId = sessionId;
    }

    public void addRevisionNote(String note) {
        revisionHistory.add(note);
    }

    public List<String> getRevisionHistorySnapshot() {
        return new ArrayList<>(revisionHistory);
    }
}
