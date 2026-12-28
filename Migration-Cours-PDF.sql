-- Appliquer dans couradis et couradis_demo avec le compte XAMPP local.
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

CREATE OR REPLACE SQL SECURITY INVOKER VIEW ressources AS
SELECT id, 'coursepdf' AS kind, 'Cours PDF' AS type, title, description, created_at, course_id, document_id, NULL AS score FROM learning_coursepdf
UNION ALL
SELECT id, 'exercise' AS kind, 'Exercice' AS type, title, description, created_at, course_id, document_id, NULL AS score FROM learning_exercise
UNION ALL
SELECT id, 'practicalsheet', 'Fiche pratique', title, description, created_at, course_id, document_id, NULL FROM learning_practicalsheet
UNION ALL
SELECT id, 'evaluation', 'Évaluation', title, description, created_at, course_id, document_id, score FROM learning_evaluation;
