-- Run this on the MySQL server that holds the FracturedSMP v4.0.0 database, as an admin user.
-- It creates a read-only user that can ONLY read the three tables FracturedLobby v4.0.0 needs.
CREATE USER IF NOT EXISTS 'lobby_reader'@'%' IDENTIFIED BY 'CHANGE_ME_TO_A_LONG_RANDOM_PASSWORD';

GRANT SELECT ON fracturedsmp.players      TO 'lobby_reader'@'%';
GRANT SELECT ON fracturedsmp.clans        TO 'lobby_reader'@'%';
GRANT SELECT ON fracturedsmp.player_roles TO 'lobby_reader'@'%';

FLUSH PRIVILEGES;
