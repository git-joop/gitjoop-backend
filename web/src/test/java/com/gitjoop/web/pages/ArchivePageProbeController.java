package com.gitjoop.web.pages;

import com.gitjoop.core.sample.ArchiveSamples;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.MoleFace;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 테스트 전용: FE-002의 실제 화면 템플릿(pages/home, archive-list, archive-detail, repo)을
 * 05-tickets.md §3.1 가짜 데이터(DigestSamples·ArchiveSamples)와 테스트용 {@code meta}로 렌더링한다.
 * 실제 컨트롤러(BE-011)와 상관없이 템플릿만 본다.
 *
 * <p>DigestSamples에 없는 시나리오: digest {@code xss}(AI 글에 HTML이 섞인 날), {@code no-rows}(소개 행 0개), home {@code faces}.
 */
@Controller
class ArchivePageProbeController {

    static final String PATH = "/_test/pages/";
    static final String XSS = "<script>alert('x')</script><b>굵게</b>";

    private final DigestSamples samples;
    private final ArchiveSamples archives;

    ArchivePageProbeController(SiteView site) {
        this.samples = new DigestSamples(site.baseUrl());
        this.archives = new ArchiveSamples(site.baseUrl());
    }

    @GetMapping(PATH + "{page}")
    String page(@PathVariable String page, @RequestParam String scenario, Model model) {
        model.addAttribute("meta", meta(page));
        switch (page) {
            case "home" -> {
                model.addAttribute("form", SubscribeForm.blank()); // GET W1은 errors를 넣지 않을 수 있다
                model.addAttribute("latest", latest(scenario));
            }
            case "archive-list" -> model.addAttribute("archive", archives.archive(scenario));
            case "archive-detail" -> model.addAttribute("digest", digest(scenario));
            case "repo" -> model.addAttribute("repo", archives.repo(scenario));
            default -> throw new IllegalArgumentException(page);
        }
        return "pages/" + page;
    }

    /** 화면마다 다른 meta: 템플릿이 기본값이 아니라 모델 값을 출력하는지 본다. */
    static PageMeta meta(String page) {
        return new PageMeta("제목 " + page + " · 깃줍", "설명 " + page, false);
    }

    /** W1 {@code latest}. {@code faces}: 표정 셋(웃는·놀란·기본)과 hook 없는 짧은 소개가 섞인 미리보기(FE-011). */
    private @Nullable HomePreviewView latest(String scenario) {
        if (scenario.equals("faces")) {
            DigestView d = samples.digestFull();
            List<RepoCardView> cards = d.top10();
            return new HomePreviewView(d.dateLabel(), d.pageUrl(), List.of(cards.get(0), cards.get(7), cards.get(5)));
        }
        DigestView digest = samples.home(scenario);
        return digest == null ? null : HomePreviewView.from(digest);
    }

    private DigestView digest(String scenario) {
        return switch (scenario) {
            case "xss" -> withTop10(samples.digestFull(), List.of(xssCard()));
            case "no-rows" -> withTop10(samples.digestFull(), List.of());
            default -> samples.digest(scenario);
        };
    }

    private static DigestView withTop10(DigestView d, List<RepoCardView> top10) {
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                top10.size(),
                top10,
                d.archiveUrl(),
                d.pageUrl());
    }

    private static RepoCardView xssCard() {
        return new RepoCardView(
                CardKind.FULL,
                "evil/repo",
                "https://github.com/evil/repo",
                "evil--repo",
                "https://gitjoop.test/archive/2026-11-25#evil--repo",
                "/repos/evil/repo",
                1,
                "1위",
                "▲1",
                RankTrend.UP,
                MoleFace.HAPPY,
                "+1",
                "1",
                "생긴 지 1일",
                "hook " + XSS,
                "oneLiner " + XSS,
                "easy " + XSS,
                "reason " + XSS,
                "evidence " + XSS,
                "detail " + XSS,
                null);
    }
}
