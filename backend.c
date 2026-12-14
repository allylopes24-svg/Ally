#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define DAYS 5
#define PERIODS 6
#define SECTIONS 2

/* ---------- Structures ---------- */

/* Singly linked list: list of subjects entered by the user */
typedef struct Subject
{
    char name[20];
    char teacher[20];
    int perWeek; /* lectures per week (for lab: number of 2-period blocks) */
    int isLab;   /* 0 = lecture, 1 = lab (needs 2 consecutive periods) */
    int section; /* 0 = Section A, 1 = Section B */
    int placed;  /* how many were actually placed in the timetable */
    struct Subject *next;
} Subject;

/* Singly linked list: the periods of one day */
typedef struct Period
{
    char subject[20];
    char teacher[20];
    int free; /* 1 = free, 0 = occupied */
    struct Period *next;
} Period;

/* Circular linked list: the days of the week (Mon -> Tue -> ... -> Fri -> Mon) */
typedef struct Day
{
    char name[10];
    Period *periods;
    struct Day *next;
} Day;

Subject *head = NULL;
Day *last[SECTIONS] = {NULL, NULL}; /* last node of the circular day list of each section */

/* ---------- Timetable creation ---------- */

void clearSlot(Period *slot)
{
    strcpy(slot->subject, "-----");
    strcpy(slot->teacher, "-----");
    slot->free = 1;
}

void createTimetable()
{
    int s, d, p;
    Day *newDay;
    Period *newPeriod, *tail;
    char *dayNames[DAYS] = {"Mon", "Tue", "Wed", "Thu", "Fri"};

    for (s = 0; s < SECTIONS; s++)
    {
        for (d = 0; d < DAYS; d++)
        {
            newDay = (Day *)malloc(sizeof(Day));
            strcpy(newDay->name, dayNames[d]);
            newDay->periods = NULL;

            /* build the period list of this day */
            tail = NULL;
            for (p = 0; p < PERIODS; p++)
            {
                newPeriod = (Period *)malloc(sizeof(Period));
                newPeriod->next = NULL;
                clearSlot(newPeriod);

                if (newDay->periods == NULL)
                {
                    newDay->periods = newPeriod;
                }
                else
                {
                    tail->next = newPeriod;
                }
                tail = newPeriod;
            }

            /* insert the day at the end of the circular list */
            if (last[s] == NULL)
            {
                last[s] = newDay;
                newDay->next = newDay;
            }
            else
            {
                newDay->next = last[s]->next;
                last[s]->next = newDay;
                last[s] = newDay;
            }
        }
    }
}

void clearTimetable()
{
    int s, d, p;
    Day *day;
    Period *slot;

    for (s = 0; s < SECTIONS; s++)
    {
        day = last[s]->next;

        for (d = 0; d < DAYS; d++)
        {
            slot = day->periods;

            for (p = 0; p < PERIODS; p++)
            {
                clearSlot(slot);
                slot = slot->next;
            }
            day = day->next;
        }
    }
}

/* ---------- Helper functions ---------- */

/* returns the d-th day (0 = Monday) of a section */
Day *getDay(int sec, int d)
{
    Day *temp = last[sec]->next;
    int i;

    for (i = 0; i < d; i++)
    {
        temp = temp->next;
    }
    return temp;
}

/* returns the p-th period (0 = first period) of a day */
Period *getPeriod(Day *day, int p)
{
    Period *temp = day->periods;
    int i;

    for (i = 0; i < p; i++)
    {
        temp = temp->next;
    }
    return temp;
}

/* TEACHER CLASH CHECK:
   is this teacher already teaching the other section at the same day and period? */
int teacherBusy(char teacher[], int sec, int d, int p)
{
    int i;
    Period *slot;

    for (i = 0; i < SECTIONS; i++)
    {
        if (i == sec)
        {
            continue;
        }

        slot = getPeriod(getDay(i, d), p);

        if (slot->free == 0 && strcmp(slot->teacher, teacher) == 0)
        {
            return 1;
        }
    }
    return 0;
}

/* is this subject already present on this day? (max once per day rule) */
int subjectOnDay(Day *day, char name[])
{
    Period *temp = day->periods;

    while (temp != NULL)
    {
        if (temp->free == 0 && strcmp(temp->subject, name) == 0)
        {
            return 1;
        }
        temp = temp->next;
    }
    return 0;
}

void placeSlot(Period *slot, Subject *sub)
{
    strcpy(slot->subject, sub->name);
    strcpy(slot->teacher, sub->teacher);
    slot->free = 0;
}

/* checks all rules for placing a subject at day d, period p */
int canPlace(Subject *sub, int d, int p)
{
    Day *day = getDay(sub->section, d);
    Period *slot = getPeriod(day, p);

    if (subjectOnDay(day, sub->name))
    {
        return 0;
    }

    if (slot->free == 0 || teacherBusy(sub->teacher, sub->section, d, p))
    {
        return 0;
    }

    if (sub->isLab)
    {
        /* lab needs the next period also free */
        if (p + 1 >= PERIODS)
        {
            return 0;
        }

        slot = getPeriod(day, p + 1);

        if (slot->free == 0 || teacherBusy(sub->teacher, sub->section, d, p + 1))
        {
            return 0;
        }
    }
    return 1;
}

/* ---------- Subject list operations ---------- */

void addSubject()
{
    Subject *newSub, *temp;
    int type;

    newSub = (Subject *)malloc(sizeof(Subject));

    printf("Enter section (1 = A, 2 = B): ");
    scanf("%d", &newSub->section);

    if (newSub->section < 1 || newSub->section > SECTIONS)
    {
        printf("Invalid section!\n");
        free(newSub);
        return;
    }
    newSub->section--;

    printf("Enter subject name (no spaces): ");
    scanf("%s", newSub->name);

    printf("Enter teacher name (no spaces): ");
    scanf("%s", newSub->teacher);

    printf("Type (1 = Lecture, 2 = Lab): ");
    scanf("%d", &type);

    if (type != 1 && type != 2)
    {
        printf("Invalid type!\n");
        free(newSub);
        return;
    }
    newSub->isLab = (type == 2);

    printf("Enter number of %s per week (1-%d): ", newSub->isLab ? "lab blocks" : "lectures", DAYS);
    scanf("%d", &newSub->perWeek);

    if (newSub->perWeek < 1 || newSub->perWeek > DAYS)
    {
        printf("Invalid count!\n");
        free(newSub);
        return;
    }

    newSub->placed = 0;
    newSub->next = NULL;

    /* insert at end of the subject list */
    if (head == NULL)
    {
        head = newSub;
    }
    else
    {
        temp = head;

        while (temp->next != NULL)
        {
            temp = temp->next;
        }
        temp->next = newSub;
    }

    printf("Subject added.\n");
}

void displaySubjects()
{
    Subject *temp = head;

    if (head == NULL)
    {
        printf("No subjects added!\n");
        return;
    }

    printf("\n%-8s %-15s %-15s %-8s %s\n", "Section", "Subject", "Teacher", "Type", "Per Week");

    while (temp != NULL)
    {
        printf("%-8c %-15s %-15s %-8s %d\n",
               'A' + temp->section, temp->name, temp->teacher,
               temp->isLab ? "Lab" : "Lecture", temp->perWeek);
        temp = temp->next;
    }
}

/* removes all slots of a subject from the timetable */
void removeSlots(char name[], int sec)
{
    int d, p;
    Day *day;
    Period *slot;

    day = last[sec]->next;

    for (d = 0; d < DAYS; d++)
    {
        slot = day->periods;

        for (p = 0; p < PERIODS; p++)
        {
            if (slot->free == 0 && strcmp(slot->subject, name) == 0)
            {
                clearSlot(slot);
            }
            slot = slot->next;
        }
        day = day->next;
    }
}

void deleteSubject()
{
    Subject *temp, *prev = NULL;
    char name[20];
    int sec;

    if (head == NULL)
    {
        printf("No subjects added!\n");
        return;
    }

    printf("Enter section (1 = A, 2 = B): ");
    scanf("%d", &sec);

    if (sec < 1 || sec > SECTIONS)
    {
        printf("Invalid section!\n");
        return;
    }
    sec--;

    printf("Enter subject name: ");
    scanf("%s", name);

    temp = head;

    while (temp != NULL && !(temp->section == sec && strcmp(temp->name, name) == 0))
    {
        prev = temp;
        temp = temp->next;
    }

    if (temp == NULL)
    {
        printf("Subject not found!\n");
        return;
    }

    if (prev == NULL)
    {
        head = temp->next;
    }
    else
    {
        prev->next = temp->next;
    }

    removeSlots(temp->name, temp->section);
    free(temp);

    printf("Subject deleted.\n");
}

/* ---------- Timetable generation ---------- */

void generate()
{
    Subject *sub;
    int pass, count, d, p, day, placed;
    int startDay = 0; /* rotates through the circular day list to spread subjects over the week */

    if (head == NULL)
    {
        printf("Add subjects first!\n");
        return;
    }

    clearTimetable();

    /* pass 1: labs first (they need 2 free periods), pass 0: lectures */
    for (pass = 1; pass >= 0; pass--)
    {
        for (sub = head; sub != NULL; sub = sub->next)
        {
            if (sub->isLab != pass)
            {
                continue;
            }

            sub->placed = 0;

            for (count = 0; count < sub->perWeek; count++)
            {
                placed = 0;

                for (d = 0; d < DAYS && !placed; d++)
                {
                    day = (startDay + d) % DAYS;

                    for (p = 0; p < PERIODS && !placed; p++)
                    {
                        if (canPlace(sub, day, p))
                        {
                            placeSlot(getPeriod(getDay(sub->section, day), p), sub);

                            if (sub->isLab)
                            {
                                placeSlot(getPeriod(getDay(sub->section, day), p + 1), sub);
                            }

                            placed = 1;
                            sub->placed++;
                        }
                    }
                }

                startDay = (startDay + 1) % DAYS;
            }
        }
    }

    printf("Timetable generated.\n");

    /* report subjects which could not be fully placed */
    for (sub = head; sub != NULL; sub = sub->next)
    {
        if (sub->placed < sub->perWeek)
        {
            printf("Warning: %s (Section %c) placed %d of %d.\n",
                   sub->name, 'A' + sub->section, sub->placed, sub->perWeek);
        }
    }
}

void displayTimetable(int sec)
{
    int d, p;
    Day *day;
    Period *slot;

    printf("\n===== TIMETABLE - SECTION %c =====\n", 'A' + sec);

    printf("%-6s", "");
    for (p = 0; p < PERIODS; p++)
    {
        printf("P%-11d", p + 1);
    }
    printf("\n");

    day = last[sec]->next;

    for (d = 0; d < DAYS; d++)
    {
        /* line 1: subjects */
        printf("%-6s", day->name);
        slot = day->periods;
        while (slot != NULL)
        {
            printf("%-12.10s", slot->subject);
            slot = slot->next;
        }
        printf("\n");

        /* line 2: teachers */
        printf("%-6s", "");
        slot = day->periods;
        while (slot != NULL)
        {
            printf("%-12.10s", slot->teacher);
            slot = slot->next;
        }
        printf("\n\n");

        day = day->next;
    }
}

/* ---------- Main ---------- */

int main()
{
    int choice, sec;

    createTimetable();

    while (1)
    {
        printf("\n1. Add Subject\n");
        printf("2. Display Subjects\n");
        printf("3. Delete Subject\n");
        printf("4. Generate Timetable\n");
        printf("5. Display Timetable\n");
        printf("6. Exit\n");

        printf("Enter your choice: ");
        scanf("%d", &choice);

        switch (choice)
        {
        case 1:
            addSubject();
            break;

        case 2:
            displaySubjects();
            break;

        case 3:
            deleteSubject();
            break;

        case 4:
            generate();
            break;

        case 5:
            printf("Enter section (1 = A, 2 = B): ");
            scanf("%d", &sec);

            if (sec < 1 || sec > SECTIONS)
            {
                printf("Invalid section!\n");
            }
            else
            {
                displayTimetable(sec - 1);
            }
            break;

        case 6:
            printf("Program terminated.\n");
            exit(0);

        default:
            printf("Invalid choice!\n");
        }
    }

    return 0;
}