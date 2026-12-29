create table daily_ops_stat
(
    stat_date          date primary key,
    active_subscribers integer,
    new_subscribers    integer,
    left_subscribers   integer,
    send_failures      integer,
    empty_searches     integer
);
