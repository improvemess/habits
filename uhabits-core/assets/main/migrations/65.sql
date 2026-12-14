create table ShareJointDays (
    share integer not null,
    timestamp integer not null,
    block text not null,
    primary key (share, timestamp));
