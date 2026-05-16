import requests
import openpyxl
from openpyxl.styles import Font, PatternFill, Alignment, Border, Side
import time
import os
import json
from datetime import datetime
from watchdog.observers import Observer
from watchdog.events import FileSystemEventHandler
import threading

# ========== CONFIGURATION ==========
MERIDIAN_API_URL = "http://localhost:8080/api/v1/documents"
CONFIG_API_URL = "http://localhost:8080/api/v1/config/excel-path"
WORKSPACE_DIR = os.path.dirname(os.path.abspath(__file__))
SYNC_DIR = os.path.join(WORKSPACE_DIR, "sync_folder")

# Default fallback
EXCEL_FILE_PATH = os.path.join(SYNC_DIR, "logistics_tracker.xlsx")

def refresh_excel_path():
    """Fetches the latest Excel path configured from the React UI."""
    global EXCEL_FILE_PATH
    try:
        resp = requests.get(CONFIG_API_URL, timeout=3)
        if resp.status_code == 200:
            path = resp.json().get("path")
            if path:
                EXCEL_FILE_PATH = path
                # Ensure the directory for this path exists
                os.makedirs(os.path.dirname(EXCEL_FILE_PATH), exist_ok=True)
    except:
        pass

LAST_PROCESSED_ID_FILE = os.path.join(SYNC_DIR, "last_id.txt")
SHEET_NAME = "Shipments"
POLL_INTERVAL = 10  # Seconds between checks

# Ensure sync directory exists
os.makedirs(SYNC_DIR, exist_ok=True)

# ========== EXCEL STYLING ==========
HEADER_FILL = PatternFill(start_color="0F172A", end_color="0F172A", fill_type="solid")
HEADER_FONT = Font(name="Inter", size=11, bold=True, color="FFFFFF")
DATA_FONT = Font(name="Inter", size=10, color="333333")
GREEN_FILL = PatternFill(start_color="D1FAE5", end_color="D1FAE5", fill_type="solid")
YELLOW_FILL = PatternFill(start_color="FEF3C7", end_color="FEF3C7", fill_type="solid")
RED_FILL = PatternFill(start_color="FEE2E2", end_color="FEE2E2", fill_type="solid")
THIN_BORDER = Border(
    left=Side(style='thin', color='CBD5E1'),
    right=Side(style='thin', color='CBD5E1'),
    top=Side(style='thin', color='CBD5E1'),
    bottom=Side(style='thin', color='CBD5E1')
)

# Column definitions
COLUMNS = [
    ("A", "ID", 8),
    ("B", "File Name", 25),
    ("C", "Document Type", 18),
    ("D", "Carrier Name", 22),
    ("E", "B/L Number", 18),
    ("F", "Total Weight (KG)", 16),
    ("G", "Confidence %", 13),
    ("H", "Status", 15),
    ("I", "Processed At", 20),
]


def get_or_create_excel():
    """Opens existing Excel or creates a new one with headers."""
    if os.path.exists(EXCEL_FILE_PATH):
        try:
            wb = openpyxl.load_workbook(EXCEL_FILE_PATH)
            ws = wb[SHEET_NAME] if SHEET_NAME in wb.sheetnames else wb.create_sheet(SHEET_NAME)
            return wb, ws
        except Exception as e:
            print(f"⚠️ Could not load Excel file (might be open in another program): {e}")
            return None, None
    
    wb = openpyxl.Workbook()
    ws = wb.active
    ws.title = SHEET_NAME
    
    # Create headers
    for col_letter, col_name, col_width in COLUMNS:
        cell = ws[f"{col_letter}1"]
        cell.value = col_name
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
        cell.alignment = Alignment(horizontal="center", vertical="center")
        cell.border = THIN_BORDER
        ws.column_dimensions[col_letter].width = col_width
    
    ws.row_dimensions[1].height = 30
    print(f"✨ Created new file: {EXCEL_FILE_PATH}")
    return wb, ws


def get_confidence_color(confidence):
    """Returns fill color based on confidence level."""
    if confidence >= 90:
        return GREEN_FILL
    elif confidence >= 70:
        return YELLOW_FILL
    return RED_FILL


def add_row_to_excel(ws, row_num, doc):
    """Adds a single document row to the Excel sheet."""
    confidence = round(doc.get("confidence", 0) * 100) if doc.get("confidence") is not None else 0
    conf_fill = get_confidence_color(confidence)
    
    # Parse the normalizedJson from the metadata
    normalized_data = {}
    json_str = doc.get("normalizedJson")
    if json_str:
        try:
            normalized_data = json.loads(json_str)
        except json.JSONDecodeError:
            pass

    status_str = doc.get("status", "UNKNOWN")
    status_display = "✅ " + status_str if status_str in ["COMPLETED", "VERIFIED"] else "❌ " + status_str

    row_data = [
        doc.get("id", ""),
        doc.get("fileName", "Unknown"),
        normalized_data.get("documentType", "Unknown"),
        normalized_data.get("carrierName", "N/A"),
        normalized_data.get("bolNumber", "N/A"),
        normalized_data.get("totalWeightKg", 0),
        confidence,
        status_display,
        doc.get("createdAt", datetime.now().strftime("%Y-%m-%d %H:%M"))
    ]
    
    for col_idx, (col_letter, _, _) in enumerate(COLUMNS):
        cell = ws[f"{col_letter}{row_num}"]
        cell.value = row_data[col_idx]
        cell.font = DATA_FONT
        cell.alignment = Alignment(vertical="center")
        cell.border = THIN_BORDER
        
        # Color the confidence column
        if col_idx == 6:  # Confidence column
            cell.fill = conf_fill
            cell.alignment = Alignment(horizontal="center", vertical="center")
            cell.number_format = '0"%"'
    
    ws.row_dimensions[row_num].height = 24


def fetch_new_documents(since_id):
    """Calls Meridian API to get documents processed after a given ID."""
    try:
        # We recently added pagination to the Spring Boot backend
        response = requests.get(
            f"{MERIDIAN_API_URL}/history?page=0&size=50",
            timeout=5
        )
        response.raise_for_status()
        
        # The backend now returns a Page object, so we extract 'content'
        data = response.json()
        all_docs = data.get("content", [])
        
        # Filter documents newer than since_id that are finished processing
        new_docs = [
            doc for doc in all_docs 
            if doc.get("id", 0) > since_id and doc.get("status") in ["COMPLETED", "VERIFIED", "FAILED"]
        ]
        return sorted(new_docs, key=lambda d: d.get("id", 0))
    
    except requests.exceptions.ConnectionError:
        print("❌ Cannot connect to Meridian. Is it running?")
        return []
    except Exception as e:
        print(f"❌ API error: {e}")
        return []


def get_last_processed_id():
    try:
        with open(LAST_PROCESSED_ID_FILE, 'r') as f:
            return int(f.read().strip())
    except:
        return 0


def save_last_processed_id(doc_id):
    with open(LAST_PROCESSED_ID_FILE, 'w') as f:
        f.write(str(doc_id))

# ========== WATCHDOG FOLDER AUTO-INGESTION ==========

class PdfHandler(FileSystemEventHandler):
    def on_created(self, event):
        if not event.is_directory and event.src_path.lower().endswith('.pdf'):
            print(f"\n📄 New PDF detected: {os.path.basename(event.src_path)}")
            # Small delay to ensure file is fully copied before uploading
            time.sleep(1)
            try:
                with open(event.src_path, 'rb') as f:
                    response = requests.post(
                        f"{MERIDIAN_API_URL}/process",
                        files={"file": f},
                        timeout=120  # LlamaParse can take time
                    )
                if response.status_code == 200:
                    print(f"✅ Successfully sent to Meridian: {os.path.basename(event.src_path)}")
                else:
                    print(f"⚠️ Failed to process {os.path.basename(event.src_path)}: {response.status_code}")
            except Exception as e:
                print(f"❌ Error uploading PDF: {e}")

def start_folder_watcher():
    observer = Observer()
    observer.schedule(PdfHandler(), path=SYNC_DIR, recursive=False)
    observer.start()
    return observer


# ========== MAIN LOOP ==========

def main():
    print("=" * 60)
    print("🚢  MERIDIAN ↔ EXCEL AUTO-SYNC + AUTO-INGEST")
    print("=" * 60)
    print(f"📁 Sync Folder: {SYNC_DIR}")
    print(f"📊 Excel Tracker: {EXCEL_FILE_PATH}")
    print(f"🔗 API: {MERIDIAN_API_URL}")
    print(f"⏱️  Polling every {POLL_INTERVAL} seconds")
    print("=" * 60)
    print("Drop PDFs into the Sync Folder to automatically process them!")
    
    last_id = get_last_processed_id()
    print(f"📌 Last processed ID: {last_id}")
    print("🔍 Watching for new documents...\n")
    
    # Start the watchdog thread
    watcher = start_folder_watcher()
    
    try:
        while True:
            # Refresh the excel path from the backend API
            refresh_excel_path()
            
            # Fetch new documents
            new_docs = fetch_new_documents(last_id)
            
            if new_docs:
                print(f"\n🆕 Found {len(new_docs)} newly processed document(s)!")
                
                wb, ws = get_or_create_excel()
                if wb and ws:
                    next_row = ws.max_row + 1
                    if ws.max_row == 1 and ws["A1"].value is None:
                         next_row = 2 # Handle empty sheet
                         
                    for doc in new_docs:
                        add_row_to_excel(ws, next_row, doc)
                        
                        # Extract basic info for logging
                        norm_data = {}
                        if doc.get("normalizedJson"):
                            try:
                                norm_data = json.loads(doc.get("normalizedJson"))
                            except: pass
                            
                        carrier = norm_data.get('carrierName', 'N/A')
                        bol = norm_data.get('bolNumber', 'N/A')
                        conf = round(doc.get('confidence', 0) * 100) if doc.get('confidence') else 0
                        
                        print(f"  ✅ Added Row {next_row}: {carrier} | {bol} | Confidence: {conf}%")
                        next_row += 1
                        last_id = max(last_id, doc.get("id", 0))
                    
                    try:
                        wb.save(EXCEL_FILE_PATH)
                        save_last_processed_id(last_id)
                        print(f"💾 Saved! {len(new_docs)} rows added to {EXCEL_FILE_PATH}.\n")
                    except Exception as e:
                        print(f"❌ Could not save Excel file. Is it open? Error: {e}")
            
            time.sleep(POLL_INTERVAL)
            
    except KeyboardInterrupt:
        print("\n\n🛑 Sync stopped.")
    finally:
        watcher.stop()
        watcher.join()

if __name__ == "__main__":
    main()
