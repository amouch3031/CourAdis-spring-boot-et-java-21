CREATE TABLE IF NOT EXISTS accounts_student (
    user_id integer NOT NULL PRIMARY KEY REFERENCES accounts_user (id),
    level text NOT NULL
);

CREATE TABLE IF NOT EXISTS accounts_notification (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    text text NOT NULL,
    created_at datetime NOT NULL,
    read bool NOT NULL,
    user_id integer NOT NULL REFERENCES accounts_user (id) 
);

CREATE TABLE IF NOT EXISTS lessons_booking (
    course_id integer NOT NULL PRIMARY KEY REFERENCES lessons_course (id),
    requested_at datetime NOT NULL,
    confirmed_at datetime NULL,
    cancelled_at datetime NULL
);

CREATE TABLE IF NOT EXISTS lessons_subject (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    name text NOT NULL UNIQUE,
    active bool NOT NULL
);

CREATE TABLE IF NOT EXISTS lessons_availability (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    start datetime NOT NULL,
    end datetime NOT NULL,
    link text NOT NULL,
    withdrawn bool NOT NULL,
    teacher_id integer NOT NULL REFERENCES accounts_teacher (user_id),
    CONSTRAINT positive_duration CHECK (end > (start))
);

CREATE TABLE IF NOT EXISTS lessons_course (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    status text NOT NULL,
    slot_id integer NOT NULL REFERENCES lessons_availability (id),
    student_id integer NOT NULL REFERENCES accounts_student (user_id),
    subject_id integer NOT NULL REFERENCES lessons_subject (id),
    CONSTRAINT valid_status CHECK (status IN ('pending', 'confirmed', 'completed', 'cancelled'))
);

CREATE TABLE IF NOT EXISTS lessons_teachersubject (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    subject_id integer NOT NULL REFERENCES lessons_subject (id),
    teacher_id integer NOT NULL REFERENCES accounts_teacher (user_id),
    CONSTRAINT unique_specialty UNIQUE (teacher_id, subject_id)
);

CREATE TABLE IF NOT EXISTS accounts_teacher (
    user_id integer NOT NULL PRIMARY KEY REFERENCES accounts_user (id),
    bio text NOT NULL
);

CREATE TABLE IF NOT EXISTS accounts_user (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    password text NOT NULL,
    last_login datetime NULL,
    is_superuser bool NOT NULL,
    first_name text NOT NULL,
    last_name text NOT NULL,
    is_staff bool NOT NULL,
    is_active bool NOT NULL,
    date_joined datetime NOT NULL,
    email text NOT NULL UNIQUE,
    role text NOT NULL,
    CONSTRAINT valid_role CHECK (role IN ('student', 'teacher', 'admin'))
);

CREATE TABLE IF NOT EXISTS billing_offer (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    name text NOT NULL UNIQUE,
    quantity integer NOT NULL CHECK (quantity >= 0),
    price decimal NOT NULL,
    target text NOT NULL,
    active bool NOT NULL,
    CONSTRAINT valid_offer CHECK ((price > '0' AND quantity > 0))
);

CREATE TABLE IF NOT EXISTS billing_payment (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    provider text NOT NULL,
    reference text NOT NULL UNIQUE,
    paid_at datetime NOT NULL,
    purchase_id integer NOT NULL UNIQUE REFERENCES billing_purchase (id) 
);

CREATE TABLE IF NOT EXISTS billing_purchase (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    quantity integer NOT NULL CHECK (quantity >= 0),
    amount decimal NOT NULL,
    created_at datetime NOT NULL,
    token char(32) NOT NULL UNIQUE,
    offer_id integer NOT NULL REFERENCES billing_offer (id),
    student_id integer NOT NULL REFERENCES accounts_student (user_id),
    CONSTRAINT valid_purchase CHECK ((amount > '0' AND quantity > 0))
);

CREATE TABLE IF NOT EXISTS billing_coursecredit (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    delta smallint NOT NULL,
    created_at datetime NOT NULL,
    course_id integer NULL REFERENCES lessons_course (id),
    student_id integer NOT NULL REFERENCES accounts_student (user_id),
    purchase_id integer NULL UNIQUE REFERENCES billing_purchase (id),
    CONSTRAINT unique_debit_or_refund UNIQUE (course_id, delta),
    CONSTRAINT credit_origin CHECK (((course_id IS NULL AND delta > 0 AND purchase_id IS NOT NULL) OR (course_id IS NOT NULL AND delta IN (-1, 1) AND purchase_id IS NULL)))
);

CREATE TABLE IF NOT EXISTS learning_document (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    name text NOT NULL,
    content BLOB NOT NULL
);

CREATE TABLE IF NOT EXISTS learning_studentprofile (
    student_id integer NOT NULL PRIMARY KEY REFERENCES accounts_student (user_id),
    category text NOT NULL,
    metrics text NOT NULL CHECK ((JSON_VALID(metrics) OR metrics IS NULL)),
    updated_at datetime NOT NULL
);

CREATE TABLE IF NOT EXISTS learning_coursereport (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    exercises text NOT NULL,
    progress text NOT NULL,
    difficulties text NOT NULL,
    comments text NOT NULL,
    has_progress bool NOT NULL,
    needs_support bool NOT NULL,
    updated_at datetime NOT NULL,
    course_id integer NOT NULL UNIQUE REFERENCES lessons_course (id) 
);

CREATE TABLE IF NOT EXISTS learning_exercise (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    title text NOT NULL,
    description text NOT NULL,
    created_at datetime NOT NULL,
    course_id integer NOT NULL REFERENCES lessons_course (id),
    document_id integer NULL UNIQUE REFERENCES learning_document (id) 
);

CREATE TABLE IF NOT EXISTS learning_coursepdf (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    title text NOT NULL,
    description text NOT NULL,
    created_at datetime NOT NULL,
    course_id integer NOT NULL REFERENCES lessons_course (id),
    document_id integer NOT NULL UNIQUE REFERENCES learning_document (id) 
);

CREATE TABLE IF NOT EXISTS learning_practicalsheet (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    title text NOT NULL,
    description text NOT NULL,
    created_at datetime NOT NULL,
    course_id integer NOT NULL REFERENCES lessons_course (id),
    document_id integer NULL UNIQUE REFERENCES learning_document (id) 
);

CREATE TABLE IF NOT EXISTS learning_evaluation (
    id integer NOT NULL PRIMARY KEY AUTOINCREMENT,
    title text NOT NULL,
    description text NOT NULL,
    created_at datetime NOT NULL,
    score decimal NOT NULL,
    course_id integer NOT NULL REFERENCES lessons_course (id),
    document_id integer NULL UNIQUE REFERENCES learning_document (id),
    CONSTRAINT score_range CHECK ((score >= '0' AND score <= '20'))
);

CREATE UNIQUE INDEX IF NOT EXISTS unique_subject_name ON lessons_subject ((LOWER(name)));

CREATE UNIQUE INDEX IF NOT EXISTS one_course_per_slot ON lessons_course (slot_id) WHERE NOT (status = 'cancelled');

CREATE UNIQUE INDEX IF NOT EXISTS unique_email_lower ON accounts_user ((LOWER(email)));

CREATE INDEX IF NOT EXISTS cours_eleve ON lessons_course(student_id,status);
CREATE INDEX IF NOT EXISTS planning ON lessons_availability(teacher_id,start);
CREATE INDEX IF NOT EXISTS credits_eleve ON billing_coursecredit(student_id);

CREATE VIEW IF NOT EXISTS vue_cours AS
SELECT c.*, a.start, a.end, a.teacher_id, m.name AS matiere,
       p.first_name || ' ' || p.last_name AS professeur,
       e.first_name || ' ' || e.last_name AS eleve,
       CASE c.status WHEN 'pending' THEN 'En attente' WHEN 'confirmed' THEN 'Confirmé'
                     WHEN 'completed' THEN 'Terminé' ELSE 'Annulé' END AS etat
FROM lessons_course c
JOIN lessons_availability a ON a.id=c.slot_id
JOIN lessons_subject m ON m.id=c.subject_id
JOIN accounts_user p ON p.id=a.teacher_id
JOIN accounts_user e ON e.id=c.student_id;

CREATE VIEW IF NOT EXISTS libres AS
SELECT a.id, a.teacher_id, a.start, a.end
FROM lessons_availability a JOIN accounts_user t ON t.id=a.teacher_id
WHERE t.is_active=1 AND a.withdrawn=0 AND a.start>CURRENT_TIMESTAMP
  AND NOT EXISTS (SELECT 1 FROM lessons_course c WHERE c.slot_id=a.id AND c.status!='cancelled');

CREATE VIEW IF NOT EXISTS ressources AS
SELECT id, 'coursepdf' AS kind, 'Cours PDF' AS type, title, description, created_at, course_id, document_id, NULL AS score FROM learning_coursepdf
UNION ALL
SELECT id, 'exercise' AS kind, 'Exercice' AS type, title, description, created_at, course_id, document_id, NULL AS score FROM learning_exercise
UNION ALL
SELECT id, 'practicalsheet', 'Fiche pratique', title, description, created_at, course_id, document_id, NULL FROM learning_practicalsheet
UNION ALL
SELECT id, 'evaluation', 'Évaluation', title, description, created_at, course_id, document_id, score FROM learning_evaluation;

CREATE TABLE IF NOT EXISTS accounts_google (
    user_id integer PRIMARY KEY REFERENCES accounts_user(id) ON DELETE CASCADE,
    subject text NOT NULL UNIQUE
);

CREATE TABLE IF NOT EXISTS learning_document_part (
    document_id integer NOT NULL REFERENCES learning_document(id) ON DELETE CASCADE,
    part_no integer NOT NULL, content BLOB NOT NULL, PRIMARY KEY(document_id,part_no)
);
