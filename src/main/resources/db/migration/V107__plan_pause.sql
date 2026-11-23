-- A plan can be paused and resumed. paused_on is the day it was paused while it is paused (null
-- while it runs); pauses holds its ended pauses as "from..to" (paused on, resumed on), separated
-- by commas. A plan date on or after a pause's from-day and before its to-day is skipped.
ALTER TABLE plan ADD COLUMN paused_on DATE;
ALTER TABLE plan ADD COLUMN pauses VARCHAR(4000);
