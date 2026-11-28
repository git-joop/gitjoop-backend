package com.gitjoop.web.fragments;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.sample.SampleViews;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** 테스트 전용: 공통 조각을 조립한 probe/layout 페이지를 SampleViews 값으로 렌더링한다. */
@Controller
class FragmentProbeController {

    static final String PATH = "/_test/fragments";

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
        var digest = samples.digestFull();
        List<RepoCardView> cards = new ArrayList<>();
        cards.addAll(digest.top10());
        cards.addAll(digest.newRepos());
        cards.addAll(digest.unanalyzed());
        cards.addAll(digest.staying());
        model.addAttribute("cards", cards);
        model.addAttribute("form", samples.form(form));
        if (withErrors) { // GET W1·W2는 errors를 넣지 않을 수 있다 (05-tickets.md §3, gitjoop-docs#19)
            model.addAttribute("errors", samples.formErrors(form));
        }
        model.addAttribute("compact", compact);
        model.addAttribute("meta", new PageMeta("테스트 제목", "테스트 설명", noindex));
        return "probe/layout";
    }
}
