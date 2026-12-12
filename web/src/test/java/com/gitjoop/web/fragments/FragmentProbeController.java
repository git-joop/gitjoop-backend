package com.gitjoop.web.fragments;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.FormSamples;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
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

    private final DigestSamples samples;
    private final FormSamples forms;

    FragmentProbeController(SiteView site) {
        this.samples = new DigestSamples(site.baseUrl());
        this.forms = new FormSamples();
    }

    @GetMapping(PATH)
    String probe(
            @RequestParam(defaultValue = "blank") String form,
            @RequestParam(defaultValue = "false") boolean compact,
            @RequestParam(defaultValue = "false") boolean noindex,
            @RequestParam(defaultValue = "true") boolean withErrors,
            Model model) {
        model.addAttribute("cards", samples.digestFull().top10());
        model.addAttribute("form", forms.form(form));
        if (withErrors) { // GET W1·W2는 errors를 넣지 않을 수 있다 (05-tickets.md §3, gitjoop-docs#19)
            model.addAttribute("errors", forms.formErrors(form));
        }
        model.addAttribute("compact", compact);
        model.addAttribute("meta", new PageMeta("테스트 제목", "테스트 설명", noindex));
        return "probe/layout";
    }
}
