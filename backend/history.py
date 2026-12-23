from time import time_ns

from sqlalchemy import (
    BigInteger,
    Column,
    MetaData,
    String,
    Table,
    create_engine,
    select,
)
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert

from schemas import HistoryItem

metadata = MetaData()

history = Table(
    "watch_history",
    metadata,
    Column("videoId", String(11), primary_key=True),
    Column("title", String(500), nullable=False),
    Column("positionMs", BigInteger, nullable=False),
    Column("watchedAtMs", BigInteger, nullable=False, index=True),
)

history_state = Table(
    "history_state",
    metadata,
    Column("id", BigInteger, primary_key=True),
    Column("cleared_at", BigInteger, nullable=False),
)


def lock_history(conn):
    insert = pg_insert if conn.dialect.name == "postgresql" else sqlite_insert

    conn.execute(
        insert(history_state)
        .values(id=1, cleared_at=0)
        .on_conflict_do_nothing()
    )

    return conn.execute(
        select(history_state.c.cleared_at)
        .where(history_state.c.id == 1)
        .with_for_update()
    ).scalar_one()


class HistoryStore:
    def __init__(self, database):
        self.engine = create_engine(
            database,
            pool_pre_ping=True,
            hide_parameters=True
        )

    def start(self):
        metadata.create_all(self.engine)

    def close(self):
        self.engine.dispose()

    def check(self):
        with self.engine.connect() as conn:
            conn.execute(select(history.c.videoId).limit(1))

    def clear(self) -> None:
        with self.engine.begin() as conn:
            previous = lock_history(conn)
            cutoff = max(previous, time_ns() // 1_000_000)

            conn.execute(history.delete())

            conn.execute(
                history_state.update()
                .where(history_state.c.id == 1)
                .values(cleared_at=cutoff)
            )

    def recent(
        self,
        updates: list[HistoryItem] | None = None
    ) -> list[dict]:

        with self.engine.begin() as conn:
            if updates:
                cutoff = lock_history(conn)

                updates = [
                    item for item in updates
                    if item.watchedAtMs > cutoff
                ]

            if updates:
                insert = (
                    pg_insert
                    if conn.dialect.name == "postgresql"
                    else sqlite_insert
                )

                rows = sorted(
                    updates,
                    key=lambda item: item.videoId
                )

                stmt = insert(history).values(
                    [item.model_dump() for item in rows]
                )

                conn.execute(
                    stmt.on_conflict_do_update(
                        index_elements=[history.c.videoId],
                        set_={
                            key: stmt.excluded[key]
                            for key in (
                                "title",
                                "positionMs",
                                "watchedAtMs"
                            )
                        },
                        where=(
                            stmt.excluded.watchedAtMs
                            > history.c.watchedAtMs
                        ),
                    )
                )

            query = (
                select(history)
                .order_by(
                    history.c.watchedAtMs.desc(),
                    history.c.videoId
                )
                .limit(50)
            )

            return [
                dict(row)
                for row in conn.execute(query).mappings()
            ]