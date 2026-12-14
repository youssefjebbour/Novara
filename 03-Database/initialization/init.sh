#!/bin/bash
set -eu
mysql --user=root --password="$MYSQL_ROOT_PASSWORD" <<SQL
CREATE DATABASE novara_user CHARACTER SET utf8mb4;
CREATE DATABASE novara_product CHARACTER SET utf8mb4;
CREATE DATABASE novara_order CHARACTER SET utf8mb4;
CREATE DATABASE novara_assistant CHARACTER SET utf8mb4;
CREATE USER 'novara_user'@'%' IDENTIFIED BY '${USER_DB_PASSWORD}';
CREATE USER 'novara_product'@'%' IDENTIFIED BY '${PRODUCT_DB_PASSWORD}';
CREATE USER 'novara_order'@'%' IDENTIFIED BY '${ORDER_DB_PASSWORD}';
CREATE USER 'novara_assistant'@'%' IDENTIFIED BY '${ASSISTANT_DB_PASSWORD}';
GRANT ALL ON novara_assistant.* TO 'novara_assistant'@'%';
GRANT ALL ON novara_user.* TO 'novara_user'@'%';
GRANT ALL ON novara_product.* TO 'novara_product'@'%';
GRANT ALL ON novara_order.* TO 'novara_order'@'%';
SQL
