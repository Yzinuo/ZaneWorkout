package com.zane.workout.coredatabase;

import androidx.annotation.NonNull;
import androidx.room.*;
import java.util.List;
import static com.zane.workout.coredatabase.TrainingDb.*;

@Database(entities={WorkoutTemplate.class, WorkoutTemplateDay.class, ExerciseRecord.class, StretchRecord.class,
        WorkoutSession.class, WorkoutExerciseItem.class, WorkoutSetLog.class, ExercisePersonalNote.class},version=5)
public abstract class TrainingDb extends RoomDatabase {
    public static final androidx.room.migration.Migration MIGRATION_1_2 =
            new androidx.room.migration.Migration(1, 2) {
                @Override public void migrate(@NonNull androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("ALTER TABLE WorkoutSession ADD COLUMN doneStretches TEXT NOT NULL DEFAULT ''");
                }
            };
    public static final androidx.room.migration.Migration MIGRATION_2_3 =
            new androidx.room.migration.Migration(2, 3) {
                @Override public void migrate(@NonNull androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("ALTER TABLE WorkoutSetLog ADD COLUMN warmup INTEGER NOT NULL DEFAULT 0");
                }
            };
    public static final androidx.room.migration.Migration MIGRATION_3_4 =
            new androidx.room.migration.Migration(3, 4) {
                @Override public void migrate(@NonNull androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("ALTER TABLE WorkoutExerciseItem ADD COLUMN targetKg TEXT NOT NULL DEFAULT ''");
                    db.execSQL("ALTER TABLE WorkoutExerciseItem ADD COLUMN targetNote TEXT NOT NULL DEFAULT ''");
                }
            };
    public static final androidx.room.migration.Migration MIGRATION_4_5 =
            new androidx.room.migration.Migration(4, 5) {
                @Override public void migrate(@NonNull androidx.sqlite.db.SupportSQLiteDatabase db) {
                    db.execSQL("ALTER TABLE WorkoutSession ADD COLUMN ended INTEGER NOT NULL DEFAULT 0");
                }
            };
    @Entity public static class WorkoutTemplate {
        @PrimaryKey @NonNull public String code="";
        public String name, source;
    }
    @Entity(primaryKeys={"code","ordinal"}) public static class WorkoutTemplateDay {
        @NonNull public String code="";
        public int ordinal;
        public String json;
    }
    @Entity public static class ExerciseRecord {
        @PrimaryKey @NonNull public String fig="";
        public String json;
    }
    @Entity public static class StretchRecord {
        @PrimaryKey @NonNull public String id="";
        public String json;
    }
    @Entity public static class WorkoutSession {
        @PrimaryKey @NonNull public String date="";
        public String template, title;
        public int ordinal;
        public long volumeGrams;
        @ColumnInfo(defaultValue="0") public boolean ended;
        @NonNull public String doneStretches="";
    }
    @Entity(foreignKeys=@ForeignKey(entity=WorkoutSession.class,parentColumns="date",childColumns="date",
            onDelete=ForeignKey.CASCADE), indices=@Index("date"))
    public static class WorkoutExerciseItem {
        @PrimaryKey @NonNull public String id="";
        @NonNull public String date="";
        public String fig, goal;
        public int position;
        @NonNull public String targetKg="";
        @NonNull public String targetNote="";
    }
    @Entity(primaryKeys={"itemId","position"},foreignKeys=@ForeignKey(entity=WorkoutExerciseItem.class,
            parentColumns="id",childColumns="itemId",onDelete=ForeignKey.CASCADE))
    public static class WorkoutSetLog {
        @NonNull public String itemId="";
        public int position;
        public String weight, reps;
        public boolean done;
        public boolean warmup;
    }
    @Entity public static class ExercisePersonalNote {
        @PrimaryKey @NonNull public String fig="";
        public String cue;
    }
    @Dao public interface Store {
        @Insert(onConflict=OnConflictStrategy.REPLACE) void template(WorkoutTemplate t);
        @Insert(onConflict=OnConflictStrategy.REPLACE) void day(WorkoutTemplateDay d);
        @Query("DELETE FROM WorkoutTemplateDay WHERE code = :code AND ordinal = :ordinal")
        void deleteDay(String code, int ordinal);
        @androidx.room.Upsert void exercise(ExerciseRecord e);
        @Insert(onConflict=OnConflictStrategy.REPLACE) void stretch(StretchRecord s);
        @Query("DELETE FROM StretchRecord") void clearStretches();
        @Insert(onConflict=OnConflictStrategy.REPLACE) void note(ExercisePersonalNote n);
        @Insert(onConflict=OnConflictStrategy.REPLACE) void session(WorkoutSession s);
        @Insert void item(WorkoutExerciseItem i);
        @Insert void sets(List<WorkoutSetLog> sets);
        @Query("DELETE FROM WorkoutSession WHERE date = :date") void deleteSession(String date);
        @Query("SELECT * FROM WorkoutSession ORDER BY date DESC") List<WorkoutSession> sessions();
        @Query("SELECT * FROM WorkoutExerciseItem ORDER BY position") List<WorkoutExerciseItem> items();
        @Query("SELECT * FROM WorkoutSetLog ORDER BY position") List<WorkoutSetLog> logs();
        @Query("SELECT * FROM ExercisePersonalNote") List<ExercisePersonalNote> notes();
        @Query("SELECT * FROM WorkoutTemplate ORDER BY code") List<WorkoutTemplate> templates();
        @Query("SELECT * FROM WorkoutTemplateDay ORDER BY ordinal") List<WorkoutTemplateDay> days();
        @Query("SELECT * FROM StretchRecord ORDER BY id") List<StretchRecord> stretches();
        @Query("SELECT count(*) FROM ExerciseRecord") int exerciseCount();
        @Query("SELECT * FROM ExerciseRecord") java.util.List<ExerciseRecord> exercises();
    }
    public abstract Store store();
}
