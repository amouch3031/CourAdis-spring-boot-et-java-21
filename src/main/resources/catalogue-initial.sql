-- Catalogue de Donnees.java, uniquement pour une installation vierge.
INSERT INTO lessons_subject(name,active) VALUES
('Mathématiques',1),('Physique-Chimie',1),('Anglais',1),
('Informatique',1),('Français',1),('Sciences de la vie',1);
INSERT INTO billing_offer(name,quantity,price,target,active) VALUES
('Découverte',1,100,'new',1),('Soutien',4,360,'support',1),
('Progression',8,680,'progress',1),('Objectif bac',12,960,'regular',1);
