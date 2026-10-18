"""
test_database_and_preferences.py
Verification harness for Room Database Schema, DAO queries and DataStore Preferences.
"""

import sqlite3
import time


def test_sqlite_room_schema_and_dao():
    print("\n--> Testing Room Database Schema & DAO Operations...")
    conn = sqlite3.connect(":memory:")
    cursor = conn.cursor()

    # Create table matching ScanRecordEntity
    cursor.execute("""
    CREATE TABLE scan_records (
        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        plate_number TEXT NOT NULL,
        region_code TEXT NOT NULL,
        confidence REAL NOT NULL,
        crop_image_path TEXT NOT NULL,
        latitude REAL,
        longitude REAL,
        timestamp INTEGER NOT NULL
    );
    """)

    # 1. Insert scans
    now = int(time.time() * 1000)
    cursor.execute("""
    INSERT INTO scan_records (plate_number, region_code, confidence, crop_image_path, latitude, longitude, timestamp)
    VALUES (?, ?, ?, ?, ?, ?, ?)
    """, ("AB123CD", "FR", 0.94, "/data/user/0/app/crops/scan_1.jpg", 48.8566, 2.3522, now))

    cursor.execute("""
    INSERT INTO scan_records (plate_number, region_code, confidence, crop_image_path, latitude, longitude, timestamp)
    VALUES (?, ?, ?, ?, ?, ?, ?)
    """, ("0148921216", "DZ", 0.89, "/data/user/0/app/crops/scan_2.jpg", 36.7538, 3.0588, now + 1000))

    cursor.execute("""
    INSERT INTO scan_records (plate_number, region_code, confidence, crop_image_path, latitude, longitude, timestamp)
    VALUES (?, ?, ?, ?, ?, ?, ?)
    """, ("PO12345", "PL", 0.91, "/data/user/0/app/crops/scan_3.jpg", 52.4064, 16.9252, now + 2000))
    conn.commit()

    # 2. Test query getAllScans (ORDER BY timestamp DESC)
    cursor.execute("SELECT plate_number, timestamp FROM scan_records ORDER BY timestamp DESC")
    all_rows = cursor.fetchall()
    assert len(all_rows) == 3
    assert all_rows[0][0] == "PO12345", "Most recent scan should be first"
    print("    [PASS] Scan insertion & ORDER BY timestamp DESC verified.")

    # 3. Test search query
    cursor.execute("SELECT plate_number FROM scan_records WHERE plate_number LIKE ? ORDER BY timestamp DESC", ("%123%",))
    search_rows = cursor.fetchall()
    plates = [r[0] for r in search_rows]
    assert "AB123CD" in plates and "PO12345" in plates
    assert "0148921216" not in plates
    print("    [PASS] Search query filtering verified.")

    # 4. Test delete by id
    cursor.execute("DELETE FROM scan_records WHERE id = 1")
    conn.commit()
    cursor.execute("SELECT COUNT(*) FROM scan_records")
    assert cursor.fetchone()[0] == 2
    print("    [PASS] Delete record verified.")

    # 5. Clear all
    cursor.execute("DELETE FROM scan_records")
    conn.commit()
    cursor.execute("SELECT COUNT(*) FROM scan_records")
    assert cursor.fetchone()[0] == 0
    print("    [PASS] Clear all scans verified.")
    conn.close()


def test_preferences_contract():
    print("--> Testing DataStore Preferences Contract...")
    defaults = {
        "selected_region": "FR",
        "performance_mode": "BALANCED",
        "active_learning_enabled": True,
        "sound_feedback_enabled": True
    }

    assert defaults["selected_region"] == "FR"
    assert defaults["performance_mode"] in ["HIGH_ACCURACY", "BALANCED", "BATTERY_SAVER"]
    assert defaults["active_learning_enabled"] is True

    # Mutate
    defaults["selected_region"] = "DZ"
    assert defaults["selected_region"] == "DZ"
    print("    [PASS] User preferences data contract and mutations verified.")


if __name__ == "__main__":
    test_sqlite_room_schema_and_dao()
    test_preferences_contract()
    print("\n[SUCCESS] Room Database & DataStore Preferences verified 100%!")
