package com.gitjoop.web.fragments;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.sample.SampleViews;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 테스트 전용: 공통 조각을 조립한 probe/layout 페이지를 렌더링한다.
 * 카드는 순위 조각(rank)이 쓰는 칸만 가진 {@link ProbeCard}로 만든다. SampleViews의 digest는 BE-016이 모양을 바꾸므로
 * 쓰지 않는다 (FE-005). 폼 값은 SampleViews를 쓴다.
 */
@Controller
class FragmentProbeController {

    static final String PATH = "/_test/fragments";

    /** 순위 조각과 probe/layout이 읽는 RepoCardView 칸만 (05-tickets.md §3 이름 그대로). */
    record ProbeCard(String anchorId, String githubUrl, String fullName, String rankLabel, String rankChange,
                     RankTrend trend) {
        static ProbeCard of(int rank, String rankChange, RankTrend trend) {
            String name = "owner/repo-" + rank;
            return new ProbeCard("owner--repo-" + rank, "https://github.com/" + name, name, rank + "위", rankChange, trend);
        }
    }

    /** 오름·내림·그대로·직전 순위 없음(rankChange = null) 한 장씩. */
    static final List<ProbeCard> CARDS = List.of(
            ProbeCard.of(1, "▲2", RankTrend.UP),
            ProbeCard.of(2, "▼1", RankTrend.DOWN),
            ProbeCard.of(3, "–", RankTrend.SAME),
            ProbeCard.of(4, null, null));

    private final SampleViews samples;

    FragmentProbeController(SiteView site) {
        this.samples = new SampleViews(site.baseUrl());
    }

    @GetMapping(PATH)
    String probe(@RequestParam(defaultValue = "blank") String form,
                 @RequestParam(defaultValue = "false") boolean compact,
                 @RequestParam(defaultValue = "false") boolean noindex,
                 @RequestParam(defaultValue = "true") boolean withErrors,
                 Model model) {
        model.addAttribute("cards", CARDS);
        model.addAttribute("form", samples.form(form));
        if (withErrors) { // GET W1·W2는 errors를 넣지 않을 수 있다 (05-tickets.md §3, gitjoop-docs#19)
            model.addAttribute("errors", samples.formErrors(form));
        }
        model.addAttribute("compact", compact);
        model.addAttribute("meta", new PageMeta("테스트 제목", "테스트 설명", noindex));
        return "probe/layout";
    }
}
