package com.gitjoop.web.fragments;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.FormSamples;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RankTrend;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 테스트 전용: 공통 조각을 조립한 probe/layout 페이지를 렌더링한다.
 * 카드는 core의 실제 DTO({@code DigestSamples} digest {@code full}의 {@code RepoCardView})로 만들어, DTO 칸 이름이 바뀌면
 * 조각 검사가 깨지게 한다 (BE-025). 폼 값은 FormSamples를 쓴다.
 */
@Controller
class FragmentProbeController {

    static final String PATH = "/_test/fragments";
    static final String BURROW_PATH = "/_test/burrow-fragments";

    private final DigestSamples samples;
    private final FormSamples forms;

    FragmentProbeController(SiteView site) {
        this.samples = new DigestSamples(site.baseUrl());
        this.forms = new FormSamples();
    }

    /**
     * probe 카드: digest full의 새로 들어온 레포 4개(1·3·5·8위). 오름·내림·그대로가 모두 있도록 3위를 ▼1(DOWN), 5위를 –(SAME)로 바꾼다
     * (FE-027 전에는 옛 top10의 계속 있는 레포 카드가 내림·그대로를 가졌다). 8위는 순위 변화 없음.
     */
    static List<RepoCardView> cards(DigestSamples samples) {
        return samples.digestFull().newRepos().stream()
                .map(c -> switch (c.rank()) {
                    case 3 -> withChange(c, "▼1", RankTrend.DOWN);
                    case 5 -> withChange(c, "–", RankTrend.SAME);
                    default -> c;
                })
                .toList();
    }

    private static RepoCardView withChange(RepoCardView c, String label, RankTrend trend) {
        return new RepoCardView(
                c.kind(),
                c.fullName(),
                c.githubUrl(),
                c.anchorId(),
                c.detailUrl(),
                c.repoLink(),
                c.rank(),
                c.rankLabel(),
                label,
                trend,
                c.face(),
                c.entryTag(),
                c.todayStars(),
                c.totalStars(),
                c.ageLabel(),
                c.hook(),
                c.label(),
                c.oneLiner(),
                c.returnNote(),
                c.easyExplanation(),
                c.reason(),
                c.evidenceText(),
                c.detailView());
    }

    @GetMapping(PATH)
    String probe(
            @RequestParam(defaultValue = "blank") String form,
            @RequestParam(defaultValue = "false") boolean compact,
            @RequestParam(defaultValue = "false") boolean noindex,
            @RequestParam(defaultValue = "true") boolean withErrors,
            @RequestParam(required = false) @Nullable String canonical,
            Model model) {
        model.addAttribute("cards", cards(samples));
        model.addAttribute("form", forms.form(form));
        if (withErrors) { // GET W1·W2는 errors를 넣지 않을 수 있다 (05-tickets.md §3, gitjoop-docs#19)
            model.addAttribute("errors", forms.formErrors(form));
        }
        model.addAttribute("compact", compact);
        model.addAttribute("meta", new PageMeta("테스트 제목", "테스트 제목", "테스트 설명", noindex, canonical));
        return "probe/layout";
    }

    /** FE-037: 아직 부르는 화면이 없는 장면·아이콘 조각을 그린다. */
    @GetMapping(BURROW_PATH)
    String burrow(Model model) {
        model.addAttribute("meta", new PageMeta("테스트 제목", "테스트 제목", "테스트 설명", false, null));
        return "probe/burrow";
    }
}
