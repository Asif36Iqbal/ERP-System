insert into role (name, description) values
 ('Administrator', 'Full access'),
 ('Sales', 'Leads, customers, sales orders'),
 ('Purchasing', 'Suppliers and purchase orders, without approval'),
 ('Purchasing manager', 'Purchasing with order approval'),
 ('Warehouse', 'Stock, receipts and shipments'),
 ('Production', 'Bills of materials and work orders'),
 ('Accountant', 'Invoices, payments and the general ledger'),
 ('Human resources', 'Employees, leave, attendance and payroll');

insert into role_permission (role_id, permission)
select r.id, p.permission
from role r
join (values
 ('Administrator', array['CRM_READ','CRM_WRITE','SALES_READ','SALES_WRITE','PURCHASE_READ','PURCHASE_WRITE','PURCHASE_APPROVE','INVENTORY_READ','INVENTORY_WRITE','MANUFACTURING_READ','MANUFACTURING_WRITE','FINANCE_READ','FINANCE_WRITE','HR_READ','HR_WRITE','PAYROLL_READ','PAYROLL_WRITE','ADMIN']),
 ('Sales', array['CRM_READ','CRM_WRITE','SALES_READ','SALES_WRITE','INVENTORY_READ']),
 ('Purchasing', array['PURCHASE_READ','PURCHASE_WRITE','INVENTORY_READ']),
 ('Purchasing manager', array['PURCHASE_READ','PURCHASE_WRITE','PURCHASE_APPROVE','INVENTORY_READ']),
 ('Warehouse', array['INVENTORY_READ','INVENTORY_WRITE','SALES_READ','PURCHASE_READ']),
 ('Production', array['MANUFACTURING_READ','MANUFACTURING_WRITE','INVENTORY_READ']),
 ('Accountant', array['FINANCE_READ','FINANCE_WRITE','SALES_READ','PURCHASE_READ','INVENTORY_READ']),
 ('Human resources', array['HR_READ','HR_WRITE','PAYROLL_READ','PAYROLL_WRITE'])
) as d(name, permissions) on d.name = r.name
cross join lateral unnest(d.permissions) as p(permission);
