-- Cada tipo de batida existe no máximo uma vez por jornada (0006 é a de feriados, de outra entrega).
-- Remove só cópias exatas (mesma jornada, tipo e horário). Se sobrar repetida com horário diferente, o índice falha e nada muda.
delete from batida b using batida k
where k.user_id = b.user_id and k.data_jornada = b.data_jornada and k.tipo = b.tipo and k.horario = b.horario and k.id < b.id;

create unique index batida_unica_idx on batida (user_id, data_jornada, tipo);
