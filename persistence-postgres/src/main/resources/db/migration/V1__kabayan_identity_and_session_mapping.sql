create table kabayan_owner (
    owner_id varchar(200) primary key,
    created_at timestamptz not null default now()
);

create table kabayan_external_identity (
    issuer text not null,
    subject text not null,
    owner_id varchar(200) not null references kabayan_owner(owner_id),
    active boolean not null default true,
    created_at timestamptz not null default now(),
    primary key (issuer, subject)
);

create index kabayan_external_identity_owner_idx on kabayan_external_identity(owner_id);

create table kabayan_personal_space (
    owner_id varchar(200) not null references kabayan_owner(owner_id),
    personal_space_id varchar(200) not null,
    is_default boolean not null default false,
    created_at timestamptz not null default now(),
    primary key (owner_id, personal_space_id)
);

create unique index kabayan_one_default_space_per_owner
    on kabayan_personal_space(owner_id) where is_default = true;

create table kabayan_space_membership (
    owner_id varchar(200) not null,
    personal_space_id varchar(200) not null,
    active boolean not null default true,
    created_at timestamptz not null default now(),
    primary key (owner_id, personal_space_id),
    foreign key (owner_id, personal_space_id)
        references kabayan_personal_space(owner_id, personal_space_id)
);

create table kabayan_runtime_session_mapping (
    mapping_id uuid primary key,
    owner_id varchar(200) not null,
    personal_space_id varchar(200) not null,
    kabayan_session_id varchar(200) not null,
    provider varchar(120) not null,
    resource_kind varchar(40) not null check (resource_kind in ('PROJECT_SESSION', 'OPERATOR_SESSION')),
    resource_id varchar(500) not null,
    environment varchar(120) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null,
    revision bigint not null check (revision >= 0),
    foreign key (owner_id, personal_space_id)
        references kabayan_personal_space(owner_id, personal_space_id),
    unique (owner_id, personal_space_id, kabayan_session_id),
    unique (owner_id, personal_space_id, provider, resource_kind, resource_id, environment),
    check (updated_at >= created_at)
);

create index kabayan_session_mapping_owner_updated_idx
    on kabayan_runtime_session_mapping(owner_id, personal_space_id, updated_at desc);
