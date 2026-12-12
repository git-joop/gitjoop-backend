package com.gitjoop.batch.admin;

import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import com.gitjoop.core.port.RepoInfoRefreshPort;
import com.gitjoop.core.port.RepoInfoRefreshResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

@Component
public class AdminRepoInfoService implements RepoInfoRefreshPort, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(AdminRepoInfoService.class);

    private final RepoInfoRefresher refresher;
    private final AdminBatchExecutor executor;

    public AdminRepoInfoService(RepoInfoRefresher refresher, AdminBatchExecutor executor) {
        this.refresher = refresher;
        this.executor = executor;
    }

    @Override
    public RepoInfoRefreshResult refreshRepoInfoNow() {
        if (!refresher.startIn(executor::execute)) {
            return RepoInfoRefreshResult.ALREADY_RUNNING;
        }
        log.info("관리 실행: 레포 정보 갱신 시작");
        return RepoInfoRefreshResult.STARTED;
    }

    @Override
    public void destroy() {
        // 이 빈이 DB·갱신 빈보다 먼저 닫혀야 실행 중인 갱신을 인터럽트하고 기다릴 수 있다.
        executor.close();
    }
}
