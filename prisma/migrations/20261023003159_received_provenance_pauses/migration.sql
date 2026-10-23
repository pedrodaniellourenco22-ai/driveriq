-- AlterTable
ALTER TABLE "shifts" ADD COLUMN     "field_sources" JSONB;

-- AlterTable
ALTER TABLE "trips" ADD COLUMN     "field_sources" JSONB,
ADD COLUMN     "net_received_cents" INTEGER;

-- CreateTable
CREATE TABLE "shift_pauses" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "shift_id" TEXT NOT NULL,
    "started_at" TIMESTAMP(3) NOT NULL,
    "ended_at" TIMESTAMP(3),
    "is_demo" BOOLEAN NOT NULL DEFAULT false,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "shift_pauses_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "shift_pauses_user_id_idx" ON "shift_pauses"("user_id");

-- CreateIndex
CREATE INDEX "shift_pauses_shift_id_idx" ON "shift_pauses"("shift_id");

-- AddForeignKey
ALTER TABLE "shift_pauses" ADD CONSTRAINT "shift_pauses_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "shift_pauses" ADD CONSTRAINT "shift_pauses_shift_id_fkey" FOREIGN KEY ("shift_id") REFERENCES "shifts"("id") ON DELETE CASCADE ON UPDATE CASCADE;
