package com.gitjoop.batch.admin;

import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.core.port.RepoDescriptionPort;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoDescriptionRunResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class AdminRepoDescriptionService implements RepoDescriptionPort {

    private static final Logger log = LoggerFactory.getLogger(AdminRepoDescriptionService.class);

    private final DescribeJob job;
    private final AdminBatchExecutor executor;

    public AdminRepoDescriptionService(DescribeJob job, AdminBatchExecutor executor) {
        this.job = job;
        this.executor = executor;
    }

    @Override
    public RepoDescriptionRunResult runRepoDescriptionsNow() {
        if (!job.enabled()) {
            return RepoDescriptionRunResult.DISABLED;
        }
        if (!job.startIn(executor::execute)) {
            return RepoDescriptionRunResult.ALREADY_RUNNING;
        }
        log.info("관리 실행: 레포 설명 작업 시작");
        return RepoDescriptionRunResult.STARTED;
    }

    @Override
    public RepoDescriptionRegenerateResult regenerateDescription(String fullName) {
        RepoDescriptionRegenerateResult result = job.regenerate(fullName);
        log.info("관리 실행: 레포 설명 다시 만들기 {} → {}", fullName, result);
        return result;
    }
}
