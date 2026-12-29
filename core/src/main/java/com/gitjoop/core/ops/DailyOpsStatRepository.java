package com.gitjoop.core.ops;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyOpsStatRepository extends JpaRepository<DailyOpsStat, LocalDate> {

    List<DailyOpsStat> findByStatDateBetween(LocalDate from, LocalDate to);

    @Query(value = "select count(*) from subscriber where status = 'ACTIVE'", nativeQuery = true)
    long countActiveSubscribers();

    @Modifying
    @Query(value = """
                    insert into daily_ops_stat as stat
                        (stat_date, active_subscribers, new_subscribers, left_subscribers, send_failures,
                         empty_searches)
                    values (:date, (select count(*) from subscriber where status = 'ACTIVE'), :joined, :left, 0, 0)
                    on conflict (stat_date) do update
                    set active_subscribers = excluded.active_subscribers,
                        new_subscribers = coalesce(stat.new_subscribers, 0) + excluded.new_subscribers,
                        left_subscribers = coalesce(stat.left_subscribers, 0) + excluded.left_subscribers
                    """, nativeQuery = true)
    int addToday(@Param("date") LocalDate date, @Param("joined") int joined, @Param("left") int left);

    @Modifying
    @Query(value = """
                    update daily_ops_stat
                    set active_subscribers = (select count(*) from subscriber where status = 'ACTIVE'),
                        new_subscribers = coalesce(new_subscribers, 0) + :joined,
                        left_subscribers = coalesce(left_subscribers, 0) + :left
                    where stat_date = :date
                    """, nativeQuery = true)
    int addIfPresent(@Param("date") LocalDate date, @Param("joined") int joined, @Param("left") int left);

    @Modifying
    @Query(value = """
                    insert into daily_ops_stat as stat
                        (stat_date, active_subscribers, new_subscribers, left_subscribers, send_failures,
                         empty_searches)
                    values (:date, (select count(*) from subscriber where status = 'ACTIVE'), 0, 0, 0, 1)
                    on conflict (stat_date) do update
                    set empty_searches = coalesce(stat.empty_searches, 0) + 1
                    """, nativeQuery = true)
    int addEmptySearch(@Param("date") LocalDate date);

    @Modifying
    @Query("update DailyOpsStat s set s.sendFailures = :failures where s.statDate = :date")
    int updateSendFailures(@Param("date") LocalDate date, @Param("failures") int failures);
}
