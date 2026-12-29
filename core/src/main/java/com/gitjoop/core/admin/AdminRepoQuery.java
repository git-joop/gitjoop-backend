package com.gitjoop.core.admin;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.ArchivedRepoRow;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.repoimage.RepoImageRepository;
import com.gitjoop.core.repoimage.RepoImageState;
import com.gitjoop.core.view.admin.AdminRepoCallView;
import com.gitjoop.core.view.admin.AdminRepoDescriptionView;
import com.gitjoop.core.view.admin.AdminRepoListRowView;
import com.gitjoop.core.view.admin.AdminRepoListView;
import com.gitjoop.core.view.admin.AdminRepoPageView;
import com.gitjoop.core.view.admin.AdminRepoVersionView;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminRepoQuery {

    public static final int REPO_LIST_LIMIT = 100;
    public static final int CALL_LIMIT = 30;

    private static final String ADMIN_REPOS = "/admin/repos/";

    private final RepoRepository repos;
    private final IntroductionRepository introductions;
    private final RepoDescriptionRepository descriptions;
    private final RepoDescriptionCallRepository calls;
    private final RepoImageRepository images;
    private final Clock clock;

    public AdminRepoQuery(
            RepoRepository repos,
            IntroductionRepository introductions,
            RepoDescriptionRepository descriptions,
            RepoDescriptionCallRepository calls,
            RepoImageRepository images,
            Clock clock) {
        this.repos = repos;
        this.introductions = introductions;
        this.descriptions = descriptions;
        this.calls = calls;
        this.images = images;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdminRepoListView repoList(@Nullable String query) {
        String part = query == null ? "" : query.replace("\0", "").strip();
        List<ArchivedRepoRow> rows = introductions.findArchivedRows(part, Limit.of(REPO_LIST_LIMIT));
        List<Long> ids = rows.stream().map(ArchivedRepoRow::repoId).toList();
        Map<Long, RepoDescription> current = ids.isEmpty()
                ? Map.of()
                : descriptions.findCurrentIn(ids).stream()
                        .collect(Collectors.toMap(RepoDescription::getRepoId, Function.identity()));
        Map<Long, RepoDescriptionCall> latest = ids.isEmpty()
                ? Map.of()
                : calls.findLatestIn(ids).stream()
                        .collect(Collectors.toMap(RepoDescriptionCall::getRepoId, Function.identity()));
        Map<Long, Boolean> hidden = imageStates(ids);
        List<AdminRepoListRowView> views = new ArrayList<>();
        for (ArchivedRepoRow row : rows) {
            RepoDescription description = current.get(row.repoId());
            RepoDescriptionCall call = latest.get(row.repoId());
            views.add(new AdminRepoListRowView(
                    row.fullName(),
                    ADMIN_REPOS + row.fullName(),
                    row.lastIntroDate(),
                    DisplayText.shortDateLabel(row.lastIntroDate()),
                    AdminText.descriptionStatus(
                            description == null ? null : description.getDescriptionDate(),
                            call == null ? null : call.getStatus(),
                            call == null ? null : call.getCallDate()),
                    AdminText.imageLabel(hidden.get(row.repoId())),
                    row.infoDate() == null ? null : DisplayText.shortDateLabel(row.infoDate()),
                    AdminText.infoFail(row.infoFailStreak())));
        }
        return new AdminRepoListView(
                views,
                part.isEmpty() ? null : part,
                AdminText.dayCost(calls.dailyAiCostOn(today()).describe()));
    }

    @Transactional(readOnly = true)
    public Optional<AdminRepoPageView> repoPage(String owner, String name) {
        return archived(owner, name).map(this::page);
    }

    @Transactional(readOnly = true)
    public Optional<String> archivedFullName(String owner, String name) {
        return archived(owner, name).map(Repo::getFullName);
    }

    private Optional<Repo> archived(String owner, String name) {
        return repos.findBestByFullNameIgnoreCase(owner + "/" + name)
                .filter(repo -> !introductions.findPublicNewEntriesByRepo(repo).isEmpty());
    }

    private AdminRepoPageView page(Repo repo) {
        long repoId = Objects.requireNonNull(repo.getId());
        String fullName = repo.getFullName();
        String base = ADMIN_REPOS + fullName;
        Boolean hidden = imageStates(List.of(repoId)).get(repoId);
        List<AdminRepoVersionView> versions = descriptions.findByRepoIdOrderByIdDesc(repoId).stream()
                .map(d -> new AdminRepoVersionView(
                        DisplayText.shortDateLabel(d.getDescriptionDate()),
                        AdminText.kindLabel(d.getKind()),
                        d.getChangeNote(),
                        d.isCurrent()))
                .toList();
        List<AdminRepoCallView> callViews = calls.findByRepoIdOrderByIdDesc(repoId, Limit.of(CALL_LIMIT)).stream()
                .map(c -> new AdminRepoCallView(
                        DisplayText.shortDateLabel(c.getCallDate()),
                        AdminText.kindLabel(c.getKind()),
                        AdminText.statusLabel(c.getStatus()),
                        AdminText.callModel(c.getModel(), c.isFallback()),
                        AdminText.judgement(c.getAffects(), c.getJudgeReason()),
                        AdminText.cost(c.getCostUsd()),
                        c.getFailureReason(),
                        AdminText.callRefusal(
                                c.getModel(), c.isRefused(), c.getRefusalCategory(), c.getRefusalExplanation()),
                        c.getAiRawOutput()))
                .toList();
        return new AdminRepoPageView(
                fullName,
                "https://github.com/" + fullName,
                "/repos/" + fullName,
                base + "/description",
                AdminText.imageLabel(hidden),
                hidden != null,
                Boolean.TRUE.equals(hidden),
                hidden == null ? null : base + "/image",
                base + "/image",
                descriptions
                        .findCurrent(repoId)
                        .map(AdminRepoQuery::description)
                        .orElse(null),
                versions,
                callViews);
    }

    private static AdminRepoDescriptionView description(RepoDescription d) {
        List<DetailDoc.FlowStep> steps = d.getHow().flow();
        List<String> flow = new ArrayList<>();
        if (steps != null) {
            for (DetailDoc.FlowStep step : steps) {
                flow.add(step.name() + " — " + step.description());
            }
        }
        return new AdminRepoDescriptionView(
                DisplayText.shortDateLabel(d.getDescriptionDate()),
                AdminText.kindLabel(d.getKind()),
                AdminText.categoryLabel(d.getCategory()),
                d.getSummary(),
                d.getFeatures(),
                d.getWhat(),
                d.getHow().paragraphs(),
                flow,
                d.getWho(),
                d.getChangeNote());
    }

    private Map<Long, Boolean> imageStates(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return images.findStatesIn(ids).stream()
                .collect(Collectors.toMap(RepoImageState::repoId, RepoImageState::hidden));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
    }
}
