-- Use this ONLY if you run your own local MySQL instead of the Docker Compose one:
--   mysql -uroot -p < scripts/create-local-databases.sql
-- Then start the services with DB_URL pointing at your MySQL (default port 3306), e.g.
--   DB_URL="jdbc:mysql://localhost:3306/inventory_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
-- The passwords below match the defaults in each application.yml (development only!).
CREATE DATABASE IF NOT EXISTS inventory_db     CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS requests_db      CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS notifications_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'inventory_user'@'%'     IDENTIFIED BY 'inventory_pass';
CREATE USER IF NOT EXISTS 'requests_user'@'%'      IDENTIFIED BY 'requests_pass';
CREATE USER IF NOT EXISTS 'notifications_user'@'%' IDENTIFIED BY 'notifications_pass';

GRANT ALL PRIVILEGES ON inventory_db.*     TO 'inventory_user'@'%';
GRANT ALL PRIVILEGES ON requests_db.*      TO 'requests_user'@'%';
GRANT ALL PRIVILEGES ON notifications_db.* TO 'notifications_user'@'%';
FLUSH PRIVILEGES;
