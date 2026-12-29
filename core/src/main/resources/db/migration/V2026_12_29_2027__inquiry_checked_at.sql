alter table inquiry add column checked_at timestamptz;

create index ix_inquiry_unchecked on inquiry (id) where checked_at is null;
