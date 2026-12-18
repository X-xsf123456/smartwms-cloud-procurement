create table if not exists sys_role (
  id bigint primary key auto_increment,
  code varchar(50) not null unique,
  name varchar(100) not null,
  enabled boolean not null default true,
  remark varchar(500),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists sys_permission (
  id bigint primary key auto_increment,
  code varchar(50) not null unique,
  name varchar(100) not null,
  enabled boolean not null default true,
  remark varchar(500),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists sys_user (
  id bigint primary key auto_increment,
  username varchar(40) not null unique,
  password varchar(100) not null,
  name varchar(60) not null,
  enabled boolean not null default true,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists sys_user_role (
  id bigint primary key auto_increment,
  user_id bigint not null,
  foreign key (user_id) references sys_user(id),
  role_id bigint not null,
  foreign key (role_id) references sys_role(id),
  unique(user_id),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists sys_role_permission (
  id bigint primary key auto_increment,
  role_id bigint not null,
  foreign key (role_id) references sys_role(id),
  permission_id bigint not null,
  foreign key (permission_id) references sys_permission(id),
  unique(role_id,permission_id),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists sys_login_log (
  id bigint primary key auto_increment,
  username varchar(50) not null,
  module varchar(64),
  action varchar(120),
  reference_no varchar(80),
  success boolean not null,
  index(username,created_at),
  index(module,created_at),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists sys_operation_log (
  id bigint primary key auto_increment,
  username varchar(50) not null,
  module varchar(64),
  action varchar(120),
  reference_no varchar(80),
  success boolean not null,
  index(username,created_at),
  index(module,created_at),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists warehouse (
  id bigint primary key auto_increment,
  code varchar(50) not null unique,
  name varchar(100) not null,
  enabled boolean not null default true,
  remark varchar(500),
  address varchar(200),
  contact varchar(60),
  phone varchar(30),
  kind varchar(50),
  capacity bigint check(capacity>=0),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists sys_user_warehouse (
  id bigint primary key auto_increment,
  user_id bigint not null,
  foreign key (user_id) references sys_user(id),
  warehouse_id bigint not null,
  foreign key (warehouse_id) references warehouse(id),
  unique(user_id,warehouse_id),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists product_category (
  id bigint primary key auto_increment,
  code varchar(50) not null unique,
  name varchar(100) not null,
  enabled boolean not null default true,
  remark varchar(500),
  parent_id bigint ,
  foreign key (parent_id) references product_category(id),
  unique(name),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists product (
  id bigint primary key auto_increment,
  code varchar(50) not null unique,
  name varchar(100) not null,
  enabled boolean not null default true,
  remark varchar(500),
  category_id bigint not null,
  foreign key (category_id) references product_category(id),
  barcode varchar(60) unique,
  unit varchar(15) not null,
  spec varchar(100),
  cost decimal(14,2) not null check(cost>=0),
  price decimal(14,2) not null check(price>=0),
  image varchar(500),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists supplier (
  id bigint primary key auto_increment,
  code varchar(50) not null unique,
  name varchar(100) not null,
  enabled boolean not null default true,
  remark varchar(500),
  address varchar(200),
  contact varchar(60),
  phone varchar(30),
  credit_code varchar(20) unique,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists customer (
  id bigint primary key auto_increment,
  code varchar(50) not null unique,
  name varchar(100) not null,
  enabled boolean not null default true,
  remark varchar(500),
  address varchar(200),
  contact varchar(60),
  phone varchar(30),
  kind varchar(50),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists purchase_order (
  id bigint primary key auto_increment,
  order_no varchar(50) not null unique,
  warehouse_id bigint not null,
  foreign key (warehouse_id) references warehouse(id),
  supplier_id bigint not null,
  foreign key (supplier_id) references supplier(id),
  status varchar(20) not null,
  remark varchar(500),
  total decimal(24,2) not null,
  creator bigint not null,
  foreign key (creator) references sys_user(id),
  reviewer bigint ,
  foreign key (reviewer) references sys_user(id),
  reviewed_at datetime,
  executor bigint ,
  foreign key (executor) references sys_user(id),
  completed_at datetime,
  index(warehouse_id,status),
  index(created_at),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists purchase_order_item (
  id bigint primary key auto_increment,
  order_id bigint not null,
  foreign key (order_id) references purchase_order(id),
  product_id bigint not null,
  foreign key (product_id) references product(id),
  qty bigint not null check(qty>0),
  price decimal(14,2) not null check(price>=0),
  received bigint default 0 not null,
  book_qty bigint,
  book_version bigint,
  difference bigint generated always as (qty-book_qty) stored,
  unique(order_id,product_id),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists inbound_order (
  id bigint primary key auto_increment,
  order_no varchar(50) not null unique,
  warehouse_id bigint not null,
  foreign key (warehouse_id) references warehouse(id),
  purchase_id bigint ,
  foreign key (purchase_id) references purchase_order(id),
  status varchar(20) not null,
  remark varchar(500),
  total decimal(24,2) not null,
  creator bigint not null,
  foreign key (creator) references sys_user(id),
  reviewer bigint ,
  foreign key (reviewer) references sys_user(id),
  reviewed_at datetime,
  executor bigint ,
  foreign key (executor) references sys_user(id),
  completed_at datetime,
  index(warehouse_id,status),
  index(created_at),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists inbound_order_item (
  id bigint primary key auto_increment,
  order_id bigint not null,
  foreign key (order_id) references inbound_order(id),
  product_id bigint not null,
  foreign key (product_id) references product(id),
  qty bigint not null check(qty>0),
  price decimal(14,2) not null check(price>=0),
  received bigint default 0 not null,
  book_qty bigint,
  book_version bigint,
  difference bigint generated always as (qty-book_qty) stored,
  unique(order_id,product_id),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists outbound_order (
  id bigint primary key auto_increment,
  order_no varchar(50) not null unique,
  warehouse_id bigint not null,
  foreign key (warehouse_id) references warehouse(id),
  customer_id bigint ,
  foreign key (customer_id) references customer(id),
  status varchar(20) not null,
  remark varchar(500),
  total decimal(24,2) not null,
  creator bigint not null,
  foreign key (creator) references sys_user(id),
  reviewer bigint ,
  foreign key (reviewer) references sys_user(id),
  reviewed_at datetime,
  executor bigint ,
  foreign key (executor) references sys_user(id),
  completed_at datetime,
  index(warehouse_id,status),
  index(created_at),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists outbound_order_item (
  id bigint primary key auto_increment,
  order_id bigint not null,
  foreign key (order_id) references outbound_order(id),
  product_id bigint not null,
  foreign key (product_id) references product(id),
  qty bigint not null check(qty>0),
  price decimal(14,2) not null check(price>=0),
  received bigint default 0 not null,
  book_qty bigint,
  book_version bigint,
  difference bigint generated always as (qty-book_qty) stored,
  unique(order_id,product_id),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists stocktake_order (
  id bigint primary key auto_increment,
  order_no varchar(50) not null unique,
  warehouse_id bigint not null,
  foreign key (warehouse_id) references warehouse(id),
  status varchar(20) not null,
  remark varchar(500),
  total decimal(24,2) not null,
  creator bigint not null,
  foreign key (creator) references sys_user(id),
  reviewer bigint ,
  foreign key (reviewer) references sys_user(id),
  reviewed_at datetime,
  executor bigint ,
  foreign key (executor) references sys_user(id),
  completed_at datetime,
  index(warehouse_id,status),
  index(created_at),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists stocktake_order_item (
  id bigint primary key auto_increment,
  order_id bigint not null,
  foreign key (order_id) references stocktake_order(id),
  product_id bigint not null,
  foreign key (product_id) references product(id),
  qty bigint not null check(qty>=0),
  price decimal(14,2) not null check(price>=0),
  received bigint default 0 not null,
  book_qty bigint,
  book_version bigint,
  difference bigint generated always as (qty-book_qty) stored,
  unique(order_id,product_id),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

-- Recycle orders without mutating their status, line items or inventory history.
create table if not exists order_recycle (
  kind enum('purchase','inbound','outbound','stocktake') not null,
  order_id bigint not null,
  deleted_by bigint not null,
  deleted_at datetime not null default current_timestamp,
  primary key (kind,order_id),
  foreign key (deleted_by) references sys_user(id)
) engine=InnoDB default charset=utf8mb4;

-- Non-order lists share a marker. The source row retains its foreign keys until purge.
create table if not exists record_recycle (
  kind varchar(32) not null,
  record_id bigint not null,
  deleted_by bigint not null,
  deleted_at datetime not null default current_timestamp,
  was_enabled boolean,
  primary key(kind,record_id),
  foreign key(deleted_by) references sys_user(id)
) engine=InnoDB default charset=utf8mb4;

-- Historical documents remain immutable when operational rows are removed.
create table if not exists order_history (
  kind varchar(16) not null,
  order_id bigint not null,
  order_no varchar(50) not null,
  warehouse_id bigint not null,
  status varchar(20) not null,
  total decimal(24,2) not null,
  completed_at datetime,
  document json not null,
  archived_at datetime not null default current_timestamp,
  primary key(kind,order_id),
  index(warehouse_id,kind,completed_at)
) engine=InnoDB default charset=utf8mb4;

-- Only daily totals survive transaction detail purge.
create table if not exists inventory_daily_removed (
  warehouse_id bigint not null,
  product_id bigint not null,
  day_key date not null,
  kind varchar(24) not null,
  delta decimal(32,0) not null,
  locked_delta decimal(32,0) not null,
  primary key(warehouse_id,product_id,day_key,kind),
  index(day_key)
) engine=InnoDB default charset=utf8mb4;

create table if not exists inventory (
  id bigint primary key auto_increment,
  warehouse_id bigint not null,
  foreign key (warehouse_id) references warehouse(id),
  product_id bigint not null,
  foreign key (product_id) references product(id),
  qty bigint not null default 0,
  locked bigint not null default 0,
  available bigint generated always as (qty-locked) stored,
  safety bigint not null default 10,
  version bigint not null default 0,
  unique(warehouse_id,product_id),
  check(qty>=locked and locked>=0 and safety>=0),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists inventory_transaction (
  id bigint primary key auto_increment,
  warehouse_id bigint not null,
  foreign key (warehouse_id) references warehouse(id),
  product_id bigint not null,
  foreign key (product_id) references product(id),
  order_no varchar(50) not null,
  kind varchar(24) not null,
  before_qty bigint not null,
  delta bigint not null,
  after_qty bigint not null,
  locked_delta bigint not null default 0,
  operator_id bigint not null,
  foreign key (operator_id) references sys_user(id),
  unique(order_no,product_id),
  index(warehouse_id,created_at),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists inventory_alert (
  id bigint primary key auto_increment,
  inventory_id bigint not null,
  foreign key (inventory_id) references inventory(id),
  status varchar(20) not null,
  opened_at datetime not null,
  unique(inventory_id),
  index(status),
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;

create table if not exists inventory_alert_record (
  id bigint primary key auto_increment,
  alert_id bigint not null,
  foreign key (alert_id) references inventory_alert(id),
  operator_id bigint ,
  foreign key (operator_id) references sys_user(id),
  note varchar(255) not null,
  created_at datetime not null default current_timestamp,
  updated_at datetime not null default current_timestamp on update current_timestamp
) engine=InnoDB default charset=utf8mb4;
