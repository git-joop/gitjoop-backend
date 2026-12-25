package com.gitjoop.batch.detail;

import com.gitjoop.core.repo.RepoDocumentKind;

record FetchedRepoDoc(RepoDocumentKind kind, String path, String content) {}
