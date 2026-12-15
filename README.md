live demo: https://time-table-generator-iotk.onrender.com

Creating a weekly timetable for multiple sections manually is time-consuming and can
lead to teacher clashes, period conflicts, and improper scheduling of lectures and labs.
The project aims to develop a menu-driven C program using linked lists to manage
subjects and generate timetables for Sections A and B while checking period availability,
avoiding repeated subjects on the same day, scheduling labs in two consecutive periods,
and minimizing teacher clashes between sections.

1. Start the program and create circular linked lists for five weekdays and singly linked
lists for six periods per day for both sections.
2. Display the menu and accept the user's choice.
3. Add Subject: Accept section, subject name, teacher name, type (lecture/lab), and
weekly frequency. Insert the subject at the end of the singly linked list.
4. Display Subjects: Traverse the subject linked list and display all subject details.
5. Delete Subject: Search for the subject by section and name. Remove its timetable slots,
delete the node, and free its memory.
6. Generate Timetable: Clear all periods and schedule labs first, followed by lectures.
Check subject repetition, period availability, and teacher clashes between sections. Place
subjects in suitable slots and update the scheduled count.
7. Display warnings for sessions that could not be scheduled.
8. Display Timetable: Accept the section and traverse its day and period lists to display
subject and teacher names for each period.
9. Repeat the menu until the user selects Exit.
10. Stop the program.
