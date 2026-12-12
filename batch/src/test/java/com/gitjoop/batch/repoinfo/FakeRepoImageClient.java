package com.gitjoop.batch.repoinfo;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 메모리 가짜 이미지 클라이언트. 부른 주소를 기록하고, 주소마다 정한 응답을 주거나 받기 실패로 답한다. */
class FakeRepoImageClient implements RepoImageClient {

    final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    final Map<String, DownloadedImage> answers = new ConcurrentHashMap<>();

    void reset() {
        calls.clear();
        answers.clear();
    }

    @Override
    public DownloadedImage download(URI uri) {
        calls.add(uri.toString());
        DownloadedImage answer = answers.get(uri.toString());
        if (answer == null) {
            throw new RepoImageException("테스트: 받기 실패 " + uri);
        }
        return answer;
    }
}
