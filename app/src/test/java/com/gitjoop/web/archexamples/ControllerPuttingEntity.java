package com.gitjoop.web.archexamples;

import com.gitjoop.core.repo.Repo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

/** FS-2를 일부러 어긴 예시: 컨트롤러가 엔티티를 모델에 넣는다. */
@Controller
public class ControllerPuttingEntity {

    public String page(Model model, Repo repo) {
        model.addAttribute("repo", repo);
        return "pages/repo";
    }
}
