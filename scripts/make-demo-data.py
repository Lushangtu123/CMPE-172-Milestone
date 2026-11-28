#!/usr/bin/env python3
"""Generate src/main/resources/demo-data.sql: python3 scripts/make-demo-data.py > src/main/resources/demo-data.sql"""
import sys
HASH = "$2a$10$1jmKx2weU4LzLmzev3qFN.tPuwTRF6QIMQwsG6Zm4PAl6LPi14kCW"  # TutorDemo123! (same as seed.sql)

tutors = [  # email, name, bio
    ("elena.garcia@example.com", "Elena Garcia", "Spanish teacher focused on real conversation and confidence."),
    ("daniel.kim@example.com", "Daniel Kim", "Software engineer who teaches programming from first principles."),
    ("amara.okafor@example.com", "Amara Okafor", "Chemistry PhD student who makes reactions make sense."),
]
customers = [("noah.brooks@example.com", "Noah Brooks")]
services = [  # tutor email, name, description, minutes
    ("priya.shah@example.com", "Calculus Readiness", "Limits, derivatives and the algebra they rely on.", 60),
    ("jordan.lee@example.com", "College Application Essays", "Find your story and shape a strong personal statement.", 45),
    ("elena.garcia@example.com", "Conversational Spanish", "Speaking practice for everyday situations.", 45),
    ("elena.garcia@example.com", "Spanish Exam Prep", "Grammar review and timed practice for AP and IB exams.", 60),
    ("daniel.kim@example.com", "Intro to Python", "Variables to functions, with small projects you finish.", 60),
    ("daniel.kim@example.com", "Data Structures Practice", "Lists, maps, trees and interview-style problems.", 60),
    ("amara.okafor@example.com", "Chemistry Fundamentals", "Stoichiometry, bonding and reactions, step by step.", 60),
]
# Upcoming open times: (tutor email, service, days from today, hour UTC). 16-23 UTC is 8am-3pm US Pacific.
upcoming = [
    ("priya.shah@example.com", "Calculus Readiness", 2, 17), ("priya.shah@example.com", "Calculus Readiness", 6, 17),
    ("priya.shah@example.com", "Algebra Coaching", 8, 18), ("priya.shah@example.com", "Physics Problem Solving", 10, 19),
    ("jordan.lee@example.com", "College Application Essays", 3, 20), ("jordan.lee@example.com", "College Application Essays", 9, 20),
    ("jordan.lee@example.com", "Essay Coaching", 7, 21),
    ("elena.garcia@example.com", "Conversational Spanish", 1, 16), ("elena.garcia@example.com", "Conversational Spanish", 4, 16),
    ("elena.garcia@example.com", "Conversational Spanish", 11, 16), ("elena.garcia@example.com", "Spanish Exam Prep", 5, 18),
    ("elena.garcia@example.com", "Spanish Exam Prep", 12, 18),
    ("daniel.kim@example.com", "Intro to Python", 2, 22), ("daniel.kim@example.com", "Intro to Python", 6, 22),
    ("daniel.kim@example.com", "Intro to Python", 13, 22), ("daniel.kim@example.com", "Data Structures Practice", 4, 23),
    ("daniel.kim@example.com", "Data Structures Practice", 9, 23),
    ("amara.okafor@example.com", "Chemistry Fundamentals", 3, 17), ("amara.okafor@example.com", "Chemistry Fundamentals", 5, 21),
    ("amara.okafor@example.com", "Chemistry Fundamentals", 10, 17), ("amara.okafor@example.com", "Chemistry Fundamentals", 14, 21),
]
# Appointments: (customer email, tutor email, service, days from today, hour UTC, status).
# Past sessions use inactive slots so they appear in history but not in availability lists.
appointments = [
    ("maya.patel@example.com", "priya.shah@example.com", "Algebra Coaching", -14, 18, "COMPLETED"),
    ("maya.patel@example.com", "daniel.kim@example.com", "Intro to Python", -7, 22, "COMPLETED"),
    ("maya.patel@example.com", "elena.garcia@example.com", "Conversational Spanish", -3, 16, "CANCELLED"),
    ("sam.rivera@example.com", "jordan.lee@example.com", "Essay Coaching", -10, 21, "COMPLETED"),
    ("noah.brooks@example.com", "amara.okafor@example.com", "Chemistry Fundamentals", -5, 17, "COMPLETED"),
    ("noah.brooks@example.com", "elena.garcia@example.com", "Spanish Exam Prep", 3, 18, "BOOKED"),
]

def q(s): return "'" + s.replace("'", "''") + "'"
def start(days, hour): return f"TIMESTAMPADD(HOUR, {hour}, TIMESTAMPADD(DAY, {days}, CAST(CURRENT_DATE AS DATETIME)))"
def end(days, hour, minutes): return f"TIMESTAMPADD(MINUTE, {minutes}, {start(days, hour)})"
svc_by = {(e, n): m for e, n, _, m in services}
svc_by.update({("priya.shah@example.com", "Algebra Coaching"): 60, ("priya.shah@example.com", "Physics Problem Solving"): 45,
               ("jordan.lee@example.com", "Essay Coaching"): 60})
def service_of(email, name):
    return (f"(SELECT sv.service_id FROM services sv JOIN providers p ON p.provider_id = sv.provider_id "
            f"JOIN users u ON u.user_id = p.user_id WHERE u.email = {q(email)} AND sv.name = {q(name)})")

out = ["""-- Extra demo data, loaded after seed.sql in the local demo and Docker Compose, and optionally
-- into RDS with scripts/load-demo-data.py. Tests use seed.sql only.
--
-- Safe on a database that already has data: no fixed IDs, every row is matched by a natural key
-- (email, tutor + subject, subject + start time) and inserted only if missing. Running it again on
-- the same UTC day adds nothing; on a later day it adds that day's fresh upcoming times.
-- Times are clean UTC hours relative to today; the connection must use a UTC session.
-- All demo accounts use the demo password (TutorDemo123!).
-- Generated by scripts/make-demo-data.py; edit the lists there rather than this SQL.
""", "-- Tutors and one more student"]
for email, name in [(e, n) for e, n, _ in tutors] + customers:
    role = "PROVIDER" if any(email == t[0] for t in tutors) else "CUSTOMER"
    out.append(f"INSERT INTO users (name, email, password_hash, role)\nSELECT {q(name)}, {q(email)}, {q(HASH)}, {q(role)}\n"
               f"FROM (SELECT 1 AS one) seed WHERE NOT EXISTS (SELECT 1 FROM users WHERE email = {q(email)});")
for email, name, bio in tutors:
    out.append(f"INSERT INTO providers (user_id, bio)\nSELECT u.user_id, {q(bio)} FROM users u\n"
               f"WHERE u.email = {q(email)} AND NOT EXISTS (SELECT 1 FROM providers p WHERE p.user_id = u.user_id);")
out.append("\n-- Subjects")
for email, name, desc, minutes in services:
    out.append(f"INSERT INTO services (provider_id, name, description, duration_minutes)\n"
               f"SELECT p.provider_id, {q(name)}, {q(desc)}, {minutes} FROM providers p JOIN users u ON u.user_id = p.user_id\n"
               f"WHERE u.email = {q(email)} AND NOT EXISTS (SELECT 1 FROM services sv WHERE sv.provider_id = p.provider_id AND sv.name = {q(name)});")

def slot(email, name, days, hour, active):
    minutes = svc_by[(email, name)]
    sid = service_of(email, name)
    return (f"INSERT INTO availability_slots (service_id, start_time, end_time, active)\n"
            f"SELECT sid.id, {start(days, hour)}, {end(days, hour, minutes)}, {'TRUE' if active else 'FALSE'}\n"
            f"FROM (SELECT {sid} AS id) sid WHERE sid.id IS NOT NULL AND NOT EXISTS (\n"
            f"  SELECT 1 FROM availability_slots s WHERE s.service_id = sid.id AND s.start_time = {start(days, hour)});")
out.append("\n-- Upcoming open times (next two weeks)")
for email, name, days, hour in upcoming:
    out.append(slot(email, name, days, hour, True))
out.append("\n-- Past and booked sessions for the demo students")
for cust, email, name, days, hour, status in appointments:
    out.append(slot(email, name, days, hour, days > 0))
    sid = service_of(email, name)
    created = f"TIMESTAMPADD(DAY, {min(days, 0) - 2}, CAST(CURRENT_DATE AS DATETIME))"
    out.append(f"INSERT INTO appointments (user_id, slot_id, status, created_at)\n"
               f"SELECT u.user_id, s.slot_id, {q(status)}, {created} FROM users u, availability_slots s\n"
               f"WHERE u.email = {q(cust)} AND s.service_id = {sid} AND s.start_time = {start(days, hour)}\n"
               f"AND NOT EXISTS (SELECT 1 FROM appointments a WHERE a.slot_id = s.slot_id);")
sys.stdout.write("\n".join(out) + "\n")
