-- 备货表新增到货天数（空运/快海/快递），发运单新增在途天数
SET @db := 'amazon';

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'stock_data' AND column_name = 'air_arrival_days') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`stock_data` ADD COLUMN `air_arrival_days` DECIMAL(10,2) DEFAULT NULL COMMENT ''空运到货天数'' AFTER `first_leg_method`'),
    'DO 0'
);
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'stock_data' AND column_name = 'fast_sea_arrival_days') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`stock_data` ADD COLUMN `fast_sea_arrival_days` DECIMAL(10,2) DEFAULT NULL COMMENT ''快海到货天数'' AFTER `air_arrival_days`'),
    'DO 0'
);
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'stock_data' AND column_name = 'express_arrival_days') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`stock_data` ADD COLUMN `express_arrival_days` DECIMAL(10,2) DEFAULT NULL COMMENT ''快递到货天数'' AFTER `fast_sea_arrival_days`'),
    'DO 0'
);
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @sql := IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = @db AND table_name = 'amz_shipment_order' AND column_name = 'in_transit_days') = 0,
    CONCAT('ALTER TABLE `', @db, '`.`amz_shipment_order` ADD COLUMN `in_transit_days` INT DEFAULT NULL COMMENT ''在途天数=交期均值+海运/空运到货天数+快递到货天数（或CLOSED上架完成时间-发运日）'' AFTER `arrival_date`'),
    'DO 0'
);
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;
