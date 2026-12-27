package com.fracturedsmp.storage;

import java.sql.Connection;
import java.sql.SQLException;

@FunctionalInterface
public interface SqlConsumer {
  void accept(Connection connection) throws SQLException;
}
