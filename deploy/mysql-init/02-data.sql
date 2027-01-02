-- 首次初始化占位数据（已脱敏，不含任何真实个人薪资或打卡记录）。
-- 生产环境请勿在此文件存放真实个人数据；实际数据请通过应用导入或私有备份恢复。
INSERT INTO settings (id, data)
VALUES (1, '{"workStart": "09:00", "workEnd": "18:00", "lunchMin": 60, "daysPerMonth": 21.75, "salaryPre": 0, "salaryPost": 0, "basis": "pre"}')
ON DUPLICATE KEY UPDATE data = data;
