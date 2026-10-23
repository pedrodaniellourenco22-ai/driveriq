-- CreateTable
CREATE TABLE "postal_places" (
    "cp7" TEXT NOT NULL,
    "lat" DOUBLE PRECISION NOT NULL,
    "lng" DOUBLE PRECISION NOT NULL,
    "freguesia" TEXT,
    "concelho" TEXT,
    "localidade" TEXT,
    "updated_at" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "postal_places_pkey" PRIMARY KEY ("cp7")
);
