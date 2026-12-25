package com.gitjoop.batch.describe;

final class CallNotRecordedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    CallNotRecordedException(long repoId, RuntimeException cause) {
        super("레포 " + repoId + "의 AI 호출 실패 행도 저장하지 못해 레포 설명 작업을 끝냅니다", cause);
    }
}
