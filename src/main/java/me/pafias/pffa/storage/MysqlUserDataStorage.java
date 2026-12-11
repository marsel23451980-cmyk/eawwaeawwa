package me.pafias.pffa.storage;

import com.zaxxer.hikari.HikariDataSource;
import me.pafias.pffa.commands.subcommands.LeaderboardCommand;
import me.pafias.pffa.objects.FfaData;
import me.pafias.pffa.objects.UserData;
import me.pafias.pffa.objects.exceptions.StorageException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

public class MysqlUserDataStorage implements UserDataStorage {

    private final HikariDataSource dataSource;

    public MysqlUserDataStorage(HikariDataSource dataSource) {
        this.dataSource = dataSource;
        try (final Connection conn = dataSource.getConnection();
             final PreparedStatement ps = conn.prepareStatement("""
                     CREATE TABLE IF NOT EXISTS ffa (
                                                 uuid varchar(36) NOT NULL,
                                                 kills INT DEFAULT 0 NOT NULL,
                                                 deaths INT DEFAULT 0 NOT NULL,
                                                 killstreak INT DEFAULT 0 NOT NULL,
                                                 xp INT DEFAULT 0 NOT NULL,
                                                 PRIMARY KEY (uuid)
                                                 );
                     """)) {
            ps.execute();
            // Tables from before the XP system get the column; existing players get the XP they would have earned
            boolean hasXp;
            try (final java.sql.ResultSet columns = conn.getMetaData().getColumns(conn.getCatalog(), null, "ffa", "xp")) {
                hasXp = columns.next();
            }
            if (!hasXp) {
                try (final java.sql.Statement st = conn.createStatement()) {
                    st.execute("ALTER TABLE ffa ADD COLUMN xp INT DEFAULT 0 NOT NULL");
                    st.execute("UPDATE ffa SET xp = kills * " + FfaData.DEFAULT_KILL_XP + " + deaths * " + FfaData.DEFAULT_DEATH_XP);
                }
            }
        } catch (SQLException e) {
            throw new StorageException("Failed to initialize the ffa table", e);
        }
    }

    private UserData fromResultSet(ResultSet resultSet) throws SQLException {
        return new UserData(
                UUID.fromString(resultSet.getString("uuid")),
                new FfaData(
                        resultSet.getInt("kills"),
                        resultSet.getInt("deaths"),
                        resultSet.getInt("killstreak"),
                        resultSet.getInt("xp")
                )
        );
    }

    @Override
    public UserData getUserData(String uuid) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT uuid, kills, deaths, killstreak, xp
                     FROM ffa
                     WHERE uuid = ?
                     """)) {
            statement.setString(1, uuid);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next())
                    return null;

                return fromResultSet(resultSet);
            }
        } catch (SQLException e) {
            throw new StorageException("Failed to load data for " + uuid, e);
        }
    }

    @Override
    public void setUserData(UserData userData) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO ffa (uuid, kills, deaths, killstreak, xp)
                     VALUES (?, ?, ?, ?, ?)
                     ON DUPLICATE KEY UPDATE
                         kills = VALUES(kills),
                         deaths = VALUES(deaths),
                         killstreak = VALUES(killstreak),
                         xp = VALUES(xp)
                     """)) {
            statement.setString(1, userData.getUniqueId().toString());
            statement.setInt(2, userData.getFfaData().getKills());
            statement.setInt(3, userData.getFfaData().getDeaths());
            statement.setInt(4, userData.getFfaData().getKillstreak());
            statement.setInt(5, userData.getFfaData().getXp());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("Failed to save data for " + userData.getUniqueId(), e);
        }
    }

    @Override
    public void setUserDataBatch(Collection<UserData> userData) {
        if (userData == null || userData.isEmpty())
            return;
        try (Connection connection = dataSource.getConnection()) {

            final boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);

            try (PreparedStatement statement =
                         connection.prepareStatement("""
                                 INSERT INTO ffa (uuid, kills, deaths, killstreak, xp)
                                 VALUES (?, ?, ?, ?, ?)
                                 ON DUPLICATE KEY UPDATE
                                     kills = VALUES(kills),
                                     deaths = VALUES(deaths),
                                     killstreak = VALUES(killstreak),
                                     xp = VALUES(xp)
                                 """)) {
                for (UserData data : userData) {
                    if (data == null)
                        continue;
                    final FfaData ffaData = data.getFfaData();
                    statement.setString(
                            1,
                            data.getUniqueId().toString()
                    );
                    statement.setInt(2, ffaData.getKills());
                    statement.setInt(3, ffaData.getDeaths());
                    statement.setInt(4, ffaData.getKillstreak());
                    statement.setInt(5, ffaData.getXp());
                    statement.addBatch();
                }

                statement.executeBatch();
                connection.commit();
            } catch (Exception e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    e.addSuppressed(rollbackException);
                }

                throw e;
            } finally {
                try {
                    connection.setAutoCommit(previousAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (Exception e) {
            throw new StorageException("Failed to batch-save player data", e);
        }
    }

    @Override
    public List<UserData> getTopStatistic(LeaderboardCommand.Statistic statistic, int resultLimit) {
        if (statistic == null || resultLimit <= 0)
            return Collections.emptyList();

        final List<UserData> list = new ArrayList<>();
        try (final Connection connection = dataSource.getConnection();
             final PreparedStatement statement = connection.prepareStatement("""
                     SELECT uuid, kills, deaths, killstreak, xp
                     FROM ffa
                     ORDER BY %s DESC
                     LIMIT %s
                     """.formatted(statistic.getDbColumnName(), resultLimit))) {
            try (final ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    list.add(fromResultSet(resultSet));
                }
            }
        } catch (Exception e) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
        }
        return list;
    }

}
