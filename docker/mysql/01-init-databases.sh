#!/bin/bash
# Runs ONCE, the first time the MySQL container starts with an empty data volume.
# Creates one logical database and one dedicated user per microservice.
# Each user can ONLY access its own database - this enforces "database per service".
# Passwords come from environment variables set in docker-compose.yml.
set -e

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE DATABASE IF NOT EXISTS inventory_db     CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS requests_db      CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS notifications_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'inventory_user'@'%'     IDENTIFIED BY '${INVENTORY_DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'requests_user'@'%'      IDENTIFIED BY '${REQUESTS_DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'notifications_user'@'%' IDENTIFIED BY '${NOTIFICATIONS_DB_PASSWORD}';

GRANT ALL PRIVILEGES ON inventory_db.*     TO 'inventory_user'@'%';
GRANT ALL PRIVILEGES ON requests_db.*      TO 'requests_user'@'%';
GRANT ALL PRIVILEGES ON notifications_db.* TO 'notifications_user'@'%';
FLUSH PRIVILEGES;
SQL
