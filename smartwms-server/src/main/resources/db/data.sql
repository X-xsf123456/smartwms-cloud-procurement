insert ignore into sys_role(id,code,name) values (1,'SUPER_ADMIN','超级管理员'),(2,'WAREHOUSE_ADMIN','仓库管理员'),(3,'OPERATOR','仓库操作员');
insert ignore into sys_permission(id,code,name) values (1,'system','系统与仓库管理'),(2,'master','维护基础资料'),(3,'order','制单与审核'),(4,'execute','执行出入库'),(5,'stock','盘点、锁定与预警'),(6,'stats','统计分析'),(7,'read','查看库存与商品');
insert ignore into sys_user(id,username,name,password) values
(1,'admin','系统管理员','$2b$10$ZL5aF68t/i2fxRWOo9KsVeB2GyThYR0BliERzilICHn.VovWaDxXu'),
(2,'manager','陈晓','$2b$10$ZL5aF68t/i2fxRWOo9KsVeB2GyThYR0BliERzilICHn.VovWaDxXu'),
(3,'operator','李明','$2b$10$ZL5aF68t/i2fxRWOo9KsVeB2GyThYR0BliERzilICHn.VovWaDxXu');
insert ignore into sys_user_role(user_id,role_id) values (1,1),(2,2),(3,3);
insert ignore into warehouse(id,code,name,kind,address,contact,capacity) values (1,'WH-SH','上海中心仓','中心仓','上海市浦东新区','陈晓',20000),(2,'WH-HZ','杭州周转仓','周转仓','杭州市余杭区','郑文',8000);
insert ignore into product_category(id,code,name) values (1,'C01','数码配件'),(2,'C02','办公耗材'),(3,'C03','包装材料');
insert ignore into supplier(id,code,name,contact) values (1,'S001','远航供应链','张经理');
insert ignore into customer(id,code,name,kind) values (1,'B001','青禾科技','企业客户');
insert ignore into product(id,code,name,category_id,unit,cost,price) values
(1,'SKU-1001','USB-C 扩展坞',1,'个',110,169),(2,'SKU-1002','无线鼠标',1,'个',55,89),(3,'SKU-2001','A4 打印纸',2,'包',18,24),(4,'SKU-3001','五层瓦楞纸箱',3,'件',3,5),(5,'SKU-2002','热敏标签纸',2,'卷',9,15);
insert into sys_role_permission(role_id,permission_id) select r.id,p.id from sys_role r cross join sys_permission p where r.id=1 or (r.id=2 and p.id<>1) or (r.id=3 and p.id in (4,7));
insert into sys_user_warehouse(user_id,warehouse_id) values (2,1),(2,2),(3,1);
