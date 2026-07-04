package com.willli.smart_scan;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import android.content.Context;

@Database(entities = { ScanResult.class }, version = 2, exportSchema = false)
public abstract class ScanDatabase extends RoomDatabase {

  private static volatile ScanDatabase INSTANCE;

  static final Migration MIGRATION_1_2 = new Migration(1, 2) {
    @Override
    public void migrate(@NonNull SupportSQLiteDatabase db) {
      db.execSQL("ALTER TABLE scan_results ADD COLUMN exported INTEGER NOT NULL DEFAULT 0");
    }
  };

  public abstract ScanResultDao scanResultDao();

  public static ScanDatabase getDatabase(final Context context) {
    if (INSTANCE == null) {
      synchronized (ScanDatabase.class) {
        if (INSTANCE == null) {
          INSTANCE = Room.databaseBuilder(context.getApplicationContext(),
              ScanDatabase.class, "scan_database")
              .addMigrations(MIGRATION_1_2)
              .allowMainThreadQueries() // 注意：生产环境中建议使用异步操作
              .build();
        }
      }
    }
    return INSTANCE;
  }
}
