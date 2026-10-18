#!/usr/bin/env python3
"""
agent_ledger.py
Git-native CLI and state manager for AI agent ticket ledger.
Tracks ticket lifecycles, runs verification evaluation harnesses,
and maintains an immutable JSONL audit trail.
"""

import argparse
import datetime
import json
import os
import re
import subprocess
import sys

LEDGER_DIR = os.path.dirname(os.path.abspath(__file__))
REPO_ROOT = os.path.abspath(os.path.join(LEDGER_DIR, ".."))
TICKETS_DIR = os.path.join(LEDGER_DIR, "tickets")
LEDGER_INDEX_PATH = os.path.join(LEDGER_DIR, "ledger.json")
AUDIT_LOG_PATH = os.path.join(LEDGER_DIR, "logs", "audit_trail.jsonl")


def parse_frontmatter(content: str):
    """Parses simple YAML frontmatter between --- markers."""
    match = re.match(r"^---\n(.*?)\n---\n(.*)$", content, re.DOTALL)
    if not match:
        return {}, content
    yaml_text, body = match.groups()
    meta = {}
    for line in yaml_text.splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if ":" in line:
            k, v = line.split(":", 1)
            k = k.strip()
            v = v.strip()
            if (v.startswith('"') and v.endswith('"')) or (v.startswith("'") and v.endswith("'")):
                v = v[1:-1]
            if v.startswith("[") and v.endswith("]"):
                items = [i.strip().strip('"').strip("'") for i in v[1:-1].split(",") if i.strip()]
                meta[k] = items
            elif v.isdigit():
                meta[k] = int(v)
            else:
                meta[k] = v
    return meta, body


def update_frontmatter(file_path: str, new_meta: dict):
    with open(file_path, "r", encoding="utf-8") as f:
        content = f.read()
    match = re.match(r"^---\n(.*?)\n---\n(.*)$", content, re.DOTALL)
    if not match:
        raise ValueError(f"No frontmatter found in {file_path}")
    yaml_text, body = match.groups()
    
    # Update lines
    lines = yaml_text.splitlines()
    updated_keys = set()
    new_lines = []
    for line in lines:
        if ":" in line and not line.strip().startswith("#"):
            k = line.split(":", 1)[0].strip()
            if k in new_meta:
                val = new_meta[k]
                if isinstance(val, list):
                    new_lines.append(f'{k}: {json.dumps(val)}')
                elif isinstance(val, int):
                    new_lines.append(f'{k}: {val}')
                else:
                    new_lines.append(f'{k}: "{val}"')
                updated_keys.add(k)
                continue
        new_lines.append(line)
        
    for k, val in new_meta.items():
        if k not in updated_keys:
            if isinstance(val, list):
                new_lines.append(f'{k}: {json.dumps(val)}')
            elif isinstance(val, int):
                new_lines.append(f'{k}: {val}')
            else:
                new_lines.append(f'{k}: "{val}"')

    new_content = "---\n" + "\n".join(new_lines) + "\n---\n" + body
    with open(file_path, "w", encoding="utf-8") as f:
        f.write(new_content)


def log_audit_event(event_type: str, ticket_id: str, details: dict):
    os.makedirs(os.path.dirname(AUDIT_LOG_PATH), exist_ok=True)
    entry = {
        "timestamp": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "event": event_type,
        "ticket_id": ticket_id,
        "details": details
    }
    with open(AUDIT_LOG_PATH, "a", encoding="utf-8") as f:
        f.write(json.dumps(entry) + "\n")


def scan_and_reindex():
    os.makedirs(TICKETS_DIR, exist_ok=True)
    tickets = {}
    for fname in sorted(os.listdir(TICKETS_DIR)):
        if fname.endswith(".md"):
            fpath = os.path.join(TICKETS_DIR, fname)
            with open(fpath, "r", encoding="utf-8") as f:
                meta, _ = parse_frontmatter(f.read())
            ticket_id = meta.get("ticket_id") or fname.replace(".md", "")
            meta["file"] = os.path.relpath(fpath, REPO_ROOT)
            tickets[ticket_id] = meta

    index = {
        "schema_version": "1.0",
        "last_updated": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "total_tickets": len(tickets),
        "tickets": tickets
    }
    with open(LEDGER_INDEX_PATH, "w", encoding="utf-8") as f:
        json.dump(index, f, indent=2)
    return tickets


def cmd_status():
    tickets = scan_and_reindex()
    print("\n========================= AGENT TICKET LEDGER STATUS =========================")
    print(f"{'TICKET ID':<12} | {'PHASE':<6} | {'STATUS':<12} | {'ASSIGNEE':<18} | {'TITLE'}")
    print("-" * 85)
    for tid, t in sorted(tickets.items()):
        phase = str(t.get("phase", "-"))
        status = t.get("status", "UNKNOWN")
        assignee = t.get("assignee", "unassigned")
        title = t.get("title", "")[:40]
        print(f"{tid:<12} | {phase:<6} | {status:<12} | {assignee:<18} | {title}")
    print("===============================================================================\n")


def find_ticket_file(ticket_id: str):
    for fname in os.listdir(TICKETS_DIR):
        if fname.startswith(ticket_id) and fname.endswith(".md"):
            return os.path.join(TICKETS_DIR, fname)
    return None


def cmd_claim(ticket_id: str, assignee: str):
    tpath = find_ticket_file(ticket_id)
    if not tpath:
        print(f"Error: Ticket '{ticket_id}' not found.", file=sys.stderr)
        sys.exit(1)
    update_frontmatter(tpath, {"status": "IN_PROGRESS", "assignee": assignee})
    scan_and_reindex()
    log_audit_event("TICKET_CLAIMED", ticket_id, {"assignee": assignee})
    print(f"Ticket {ticket_id} successfully claimed by '{assignee}'. Status: IN_PROGRESS.")


def cmd_verify(ticket_id: str):
    tpath = find_ticket_file(ticket_id)
    if not tpath:
        print(f"Error: Ticket '{ticket_id}' not found.", file=sys.stderr)
        sys.exit(1)
    with open(tpath, "r", encoding="utf-8") as f:
        meta, _ = parse_frontmatter(f.read())
    cmd = meta.get("verification_command")
    if not cmd:
        print(f"No verification command specified for {ticket_id}. Skipping test.")
        update_frontmatter(tpath, {"status": "VERIFIED"})
        scan_and_reindex()
        return

    print(f"\n--> Running Verification Harness for {ticket_id}:")
    print(f"    Command: {cmd}\n")
    proc = subprocess.run(cmd, shell=True, cwd=REPO_ROOT)
    if proc.returncode == 0:
        print(f"\n[PASS] Verification passed for {ticket_id}!")
        update_frontmatter(tpath, {"status": "VERIFIED"})
        scan_and_reindex()
        log_audit_event("TICKET_VERIFIED", ticket_id, {"command": cmd, "returncode": 0})
    else:
        print(f"\n[FAIL] Verification failed for {ticket_id} with exit code {proc.returncode}!", file=sys.stderr)
        sys.exit(proc.returncode)


def cmd_close(ticket_id: str, commit_hash: str = ""):
    tpath = find_ticket_file(ticket_id)
    if not tpath:
        print(f"Error: Ticket '{ticket_id}' not found.", file=sys.stderr)
        sys.exit(1)
    new_meta = {"status": "CLOSED"}
    if commit_hash:
        new_meta["commit_hash"] = commit_hash
    update_frontmatter(tpath, new_meta)
    scan_and_reindex()
    log_audit_event("TICKET_CLOSED", ticket_id, {"commit_hash": commit_hash})
    print(f"Ticket {ticket_id} successfully marked CLOSED.")


def main():
    parser = argparse.ArgumentParser(description="Git-Native Agent Ticket Ledger")
    subparsers = parser.add_subparsers(dest="command")

    subparsers.add_parser("status", help="Show all tickets and ledger status")
    subparsers.add_parser("sync", help="Scan ticket files and rebuild ledger.json")

    claim_p = subparsers.add_parser("claim", help="Claim a ticket and mark IN_PROGRESS")
    claim_p.add_argument("ticket_id", help="Ticket ID (e.g. TICK-021)")
    claim_p.add_argument("assignee", help="Agent or role name")

    verify_p = subparsers.add_parser("verify", help="Execute ticket evaluation harness")
    verify_p.add_argument("ticket_id", help="Ticket ID")

    close_p = subparsers.add_parser("close", help="Close ticket upon git commit")
    close_p.add_argument("ticket_id", help="Ticket ID")
    close_p.add_argument("--commit", default="", help="Git commit hash")

    args = parser.parse_args()
    if args.command == "status" or not args.command:
        cmd_status()
    elif args.command == "sync":
        scan_and_reindex()
        print("Ledger index rebuilt.")
    elif args.command == "claim":
        cmd_claim(args.ticket_id, args.assignee)
    elif args.command == "verify":
        cmd_verify(args.ticket_id)
    elif args.command == "close":
        cmd_close(args.ticket_id, args.commit)


if __name__ == "__main__":
    main()
