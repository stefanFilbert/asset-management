# Backups

To do in build step 9 (docs/Module_Layout.md §6): daily PostgreSQL full backup + WAL archiving
(RPO ≤ 15 min, RTO ≤ 4 h), daily copy of object storage to a second location, and a tested
restore script (NFR-REL-02/03).
