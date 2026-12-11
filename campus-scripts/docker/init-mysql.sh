#!/bin/sh
set -eu

# Run by the official MySQL entrypoint after its temporary server starts.
# Create databases first, then apply migrations in numeric version order.
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
mysql --protocol=socket --user=root --default-character-set=utf8mb4 < /opt/campus/sql/init-databases.sql
for migration in $(find /opt/campus/sql -name 'V*.sql' | sort -V); do
    echo "Applying $(basename "$migration")"
    mysql --protocol=socket --user=root --default-character-set=utf8mb4 --database=campus_user < "$migration"
done
