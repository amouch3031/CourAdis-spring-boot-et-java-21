CREATE TABLE IF NOT EXISTS accounts_user (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    password VARCHAR(255) NOT NULL,
    last_login DATETIME(6) NULL,
    is_superuser TINYINT NOT NULL,
    first_name VARCHAR(150) NOT NULL,
    last_name VARCHAR(150) NOT NULL,
    is_staff TINYINT NOT NULL,
    is_active TINYINT NOT NULL,
    date_joined DATETIME(6) NOT NULL,
    email VARCHAR(254) NOT NULL UNIQUE,
    role VARCHAR(16) NOT NULL,
    CONSTRAINT valid_role CHECK (role IN ('student', 'teacher', 'admin'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS accounts_student (
    user_id INT NOT NULL PRIMARY KEY,
    level VARCHAR(100) NOT NULL,
    FOREIGN KEY (`user_id`) REFERENCES accounts_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS accounts_teacher (
    user_id INT NOT NULL PRIMARY KEY,
    bio TEXT NOT NULL,
    FOREIGN KEY (`user_id`) REFERENCES accounts_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lessons_subject (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(255) NOT NULL UNIQUE,
    active TINYINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lessons_teachersubject (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    subject_id INT NOT NULL,
    teacher_id INT NOT NULL,
    CONSTRAINT unique_specialty UNIQUE (teacher_id, subject_id),
    FOREIGN KEY (`subject_id`) REFERENCES lessons_subject (id),
    FOREIGN KEY (`teacher_id`) REFERENCES accounts_teacher (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lessons_availability (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    start DATETIME(6) NOT NULL,
    end DATETIME(6) NOT NULL,
    link VARCHAR(550) NOT NULL,
    withdrawn TINYINT NOT NULL,
    teacher_id INT NOT NULL,
    CONSTRAINT positive_duration CHECK (end > (start)),
    INDEX planning (teacher_id,start),
    FOREIGN KEY (`teacher_id`) REFERENCES accounts_teacher (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lessons_course (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    status VARCHAR(16) NOT NULL,
    slot_id INT NOT NULL,
    student_id INT NOT NULL,
    subject_id INT NOT NULL,
    CONSTRAINT valid_status CHECK (status IN ('pending', 'confirmed', 'completed', 'cancelled')),
    active_slot INT AS (CASE WHEN status <> 'cancelled' THEN slot_id ELSE NULL END) PERSISTENT,
    UNIQUE KEY one_course_per_slot (active_slot),
    INDEX cours_eleve (student_id,status),
    FOREIGN KEY (`slot_id`) REFERENCES lessons_availability (id),
    FOREIGN KEY (`student_id`) REFERENCES accounts_student (user_id),
    FOREIGN KEY (`subject_id`) REFERENCES lessons_subject (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS lessons_booking (
    course_id INT NOT NULL PRIMARY KEY,
    requested_at DATETIME(6) NOT NULL,
    confirmed_at DATETIME(6) NULL,
    cancelled_at DATETIME(6) NULL,
    FOREIGN KEY (`course_id`) REFERENCES lessons_course (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS billing_offer (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(255) NOT NULL UNIQUE,
    quantity INT NOT NULL CHECK (quantity >= 0),
    price DECIMAL(12,2) NOT NULL,
    target VARCHAR(30) NOT NULL,
    active TINYINT NOT NULL,
    CONSTRAINT valid_offer CHECK ((price > 0 AND quantity > 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS billing_purchase (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    quantity INT NOT NULL CHECK (quantity >= 0),
    amount DECIMAL(12,2) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    token VARCHAR(64) NOT NULL UNIQUE,
    offer_id INT NOT NULL,
    student_id INT NOT NULL,
    CONSTRAINT valid_purchase CHECK ((amount > 0 AND quantity > 0)),
    FOREIGN KEY (`offer_id`) REFERENCES billing_offer (id),
    FOREIGN KEY (`student_id`) REFERENCES accounts_student (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS billing_payment (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    provider VARCHAR(100) NOT NULL,
    reference VARCHAR(100) NOT NULL UNIQUE,
    paid_at DATETIME(6) NOT NULL,
    purchase_id INT NOT NULL UNIQUE,
    FOREIGN KEY (`purchase_id`) REFERENCES billing_purchase (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS billing_coursecredit (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    delta smallint NOT NULL,
    created_at DATETIME(6) NOT NULL,
    course_id INT NULL,
    student_id INT NOT NULL,
    purchase_id INT NULL UNIQUE,
    CONSTRAINT unique_debit_or_refund UNIQUE (course_id, delta),
    CONSTRAINT credit_origin CHECK (((course_id IS NULL AND delta > 0 AND purchase_id IS NOT NULL) OR (course_id IS NOT NULL AND delta IN (-1, 1) AND purchase_id IS NULL))),
    INDEX credits_eleve (student_id),
    FOREIGN KEY (`course_id`) REFERENCES lessons_course (id),
    FOREIGN KEY (`student_id`) REFERENCES accounts_student (user_id),
    FOREIGN KEY (`purchase_id`) REFERENCES billing_purchase (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS accounts_notification (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `text` TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    `read` TINYINT NOT NULL,
    user_id INT NOT NULL,
    FOREIGN KEY (`user_id`) REFERENCES accounts_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS learning_studentprofile (
    student_id INT NOT NULL PRIMARY KEY,
    category VARCHAR(32) NOT NULL,
    metrics TEXT NOT NULL CHECK ((JSON_VALID(metrics) OR metrics IS NULL)),
    updated_at DATETIME(6) NOT NULL,
    FOREIGN KEY (`student_id`) REFERENCES accounts_student (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS learning_coursereport (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    exercises TEXT NOT NULL,
    progress TEXT NOT NULL,
    difficulties TEXT NOT NULL,
    comments TEXT NOT NULL,
    has_progress TINYINT NOT NULL,
    needs_support TINYINT NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    course_id INT NOT NULL UNIQUE,
    FOREIGN KEY (`course_id`) REFERENCES lessons_course (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS learning_document (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(255) NOT NULL,
    content MEDIUMBLOB NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS learning_exercise (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    title VARCHAR(180) NOT NULL,
    description TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    course_id INT NOT NULL,
    document_id INT NULL UNIQUE,
    FOREIGN KEY (`course_id`) REFERENCES lessons_course (id),
    FOREIGN KEY (`document_id`) REFERENCES learning_document (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS learning_coursepdf (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    title VARCHAR(180) NOT NULL,
    description TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    course_id INT NOT NULL,
    document_id INT NOT NULL UNIQUE,
    FOREIGN KEY (`course_id`) REFERENCES lessons_course (id),
    FOREIGN KEY (`document_id`) REFERENCES learning_document (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS learning_practicalsheet (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    title VARCHAR(180) NOT NULL,
    description TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    course_id INT NOT NULL,
    document_id INT NULL UNIQUE,
    FOREIGN KEY (`course_id`) REFERENCES lessons_course (id),
    FOREIGN KEY (`document_id`) REFERENCES learning_document (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS learning_evaluation (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    title VARCHAR(180) NOT NULL,
    description TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    score DECIMAL(6,3) NOT NULL,
    course_id INT NOT NULL,
    document_id INT NULL UNIQUE,
    CONSTRAINT score_range CHECK ((score >= 0 AND score <= 20)),
    FOREIGN KEY (`course_id`) REFERENCES lessons_course (id),
    FOREIGN KEY (`document_id`) REFERENCES learning_document (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS accounts_google (
    user_id INT PRIMARY KEY,
    subject VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    FOREIGN KEY (user_id) REFERENCES accounts_user(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- Les morceaux supplémentaires évitent de modifier max_allowed_packet dans XAMPP.
CREATE TABLE IF NOT EXISTS learning_document_part (
    document_id INT NOT NULL,
    part_no SMALLINT NOT NULL,
    content MEDIUMBLOB NOT NULL,
    PRIMARY KEY (document_id,part_no),
    FOREIGN KEY (document_id) REFERENCES learning_document(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE OR REPLACE SQL SECURITY INVOKER VIEW vue_cours AS
SELECT c.*, a.start, a.end, a.teacher_id, m.name AS matiere,
       CONCAT(p.first_name, ' ', p.last_name) AS professeur,
       CONCAT(e.first_name, ' ', e.last_name) AS eleve,
       CASE c.status WHEN 'pending' THEN 'En attente' WHEN 'confirmed' THEN 'Confirmé'
                     WHEN 'completed' THEN 'Terminé' ELSE 'Annulé' END AS etat
FROM lessons_course c
JOIN lessons_availability a ON a.id=c.slot_id
JOIN lessons_subject m ON m.id=c.subject_id
JOIN accounts_user p ON p.id=a.teacher_id
JOIN accounts_user e ON e.id=c.student_id;

CREATE OR REPLACE SQL SECURITY INVOKER VIEW libres AS
SELECT a.id, a.teacher_id, a.start, a.end
FROM lessons_availability a JOIN accounts_user t ON t.id=a.teacher_id
WHERE t.is_active=1 AND a.withdrawn=0 AND a.start>UTC_TIMESTAMP()
  AND NOT EXISTS (SELECT 1 FROM lessons_course c WHERE c.slot_id=a.id AND c.status!='cancelled');

CREATE OR REPLACE SQL SECURITY INVOKER VIEW ressources AS
SELECT id, 'coursepdf' AS kind, 'Cours PDF' AS type, title, description, created_at, course_id, document_id, NULL AS score FROM learning_coursepdf
UNION ALL
SELECT id, 'exercise' AS kind, 'Exercice' AS type, title, description, created_at, course_id, document_id, NULL AS score FROM learning_exercise
UNION ALL
SELECT id, 'practicalsheet', 'Fiche pratique', title, description, created_at, course_id, document_id, NULL FROM learning_practicalsheet
UNION ALL
SELECT id, 'evaluation', 'Évaluation', title, description, created_at, course_id, document_id, score FROM learning_evaluation;
