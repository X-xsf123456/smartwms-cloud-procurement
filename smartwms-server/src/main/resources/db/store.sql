-- Customer portal. Apply after schema.sql, including on existing installations.
create table if not exists store_account (
  id bigint primary key auto_increment,
  customer_id bigint not null unique,
  username varchar(40) not null unique,
  password_hash varchar(100) not null,
  display_name varchar(60) not null,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  foreign key(customer_id) references customer(id)
) engine=InnoDB default charset=utf8mb4;

-- One shared namespace prevents a phone number from pointing to a different
-- account than an existing numeric username. Preserve all legacy usernames.
create table if not exists store_identity (
  identifier varchar(254) character set ascii collate ascii_bin primary key,
  account_id bigint not null,
  kind enum('username','phone','email') not null,
  unique(account_id,kind),
  foreign key(account_id) references store_account(id)
) engine=InnoDB;

insert into store_identity(identifier,account_id,kind)
select lower(a.username),a.id,'username' from store_account a
where not exists (select 1 from store_identity i where i.account_id=a.id and i.kind='username');

-- A new binding must prove ownership. Never trust legacy contact fields implicitly.
create table if not exists store_verification (
  identifier varchar(254) character set ascii collate ascii_bin primary key,
  proof_id char(36) not null,
  preview boolean not null,
  verified_at datetime not null default current_timestamp,
  foreign key(identifier) references store_identity(identifier) on delete cascade
) engine=InnoDB;

-- Missing row = original password, including sessions issued before this migration.
create table if not exists store_password_epoch (
  account_id bigint primary key,
  revision bigint not null,
  foreign key(account_id) references store_account(id) on delete cascade
) engine=InnoDB;

create table if not exists sys_user_avatar (
  user_id bigint primary key,
  jpeg mediumblob not null,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  foreign key(user_id) references sys_user(id) on delete cascade
) engine=InnoDB;

create table if not exists store_avatar (
  account_id bigint primary key,
  jpeg mediumblob not null,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  foreign key(account_id) references store_account(id)
) engine=InnoDB default charset=utf8mb4;

create table if not exists store_address (
  id bigint primary key auto_increment,
  account_id bigint not null,
  recipient varchar(60) not null,
  phone varchar(24) not null,
  address varchar(200) not null,
  is_default boolean not null default false,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  foreign key(account_id) references store_account(id)
) engine=InnoDB default charset=utf8mb4;

create table if not exists store_selection (
  account_id bigint not null,
  product_id bigint not null,
  qty bigint not null default 0 check(qty between 0 and 9999),
  favorite boolean not null default false,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  primary key(account_id,product_id),
  foreign key(account_id) references store_account(id),
  foreign key(product_id) references product(id)
) engine=InnoDB default charset=utf8mb4;

-- Lists are shopping templates, independent of orders, reservations and cart lines.
create table if not exists store_list (
  id bigint primary key auto_increment,
  account_id bigint not null,
  name varchar(40) not null,
  revision int not null default 1,
  updated_at datetime not null default current_timestamp on update current_timestamp,
  unique(account_id,name),
  foreign key(account_id) references store_account(id) on delete cascade
) engine=InnoDB default charset=utf8mb4;

-- Keep the last known SKU and price even after a product is removed from the catalog.
create table if not exists store_list_item (
  list_id bigint not null,
  product_id bigint not null,
  position_no int not null,
  name varchar(100) not null,
  code varchar(50) not null,
  unit varchar(15) not null,
  price decimal(14,2) not null,
  qty int not null check(qty between 1 and 9999),
  primary key(list_id,product_id),
  foreign key(list_id) references store_list(id) on delete cascade
) engine=InnoDB default charset=utf8mb4;

create table if not exists store_order (
  order_id bigint primary key,
  account_id bigint not null,
  request_id varchar(64) not null,
  recipient varchar(60) not null,
  phone varchar(24) not null,
  address varchar(200) not null,
  carrier varchar(50),
  tracking_no varchar(64),
  shipped_at datetime,
  received_at datetime,
  created_at datetime not null default current_timestamp,
  unique(account_id,request_id),
  foreign key(order_id) references outbound_order(id),
  foreign key(account_id) references store_account(id)
) engine=InnoDB default charset=utf8mb4;

create table if not exists store_hold (
  inventory_id bigint not null,
  order_id bigint not null,
  qty bigint not null check(qty>0),
  primary key(inventory_id,order_id),
  foreign key(inventory_id) references inventory(id),
  foreign key(order_id) references store_order(order_id)
) engine=InnoDB default charset=utf8mb4;

create table if not exists store_event (
  id bigint primary key auto_increment,
  order_id bigint not null,
  message varchar(100) not null,
  seen boolean not null default false,
  created_at datetime not null default current_timestamp,
  foreign key(order_id) references store_order(order_id)
) engine=InnoDB default charset=utf8mb4;

-- Disabled, roleless ledger identity. Never eligible for staff login or role assignment.
insert ignore into sys_user(username,name,password,enabled) values ('@store','客户自助下单','!',false);
