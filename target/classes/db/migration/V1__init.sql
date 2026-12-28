CREATE TABLE app_users (
    id UUID PRIMARY KEY,
    google_sub VARCHAR(255) NOT NULL UNIQUE,
    email VARCHAR(320) NOT NULL,
    name VARCHAR(255) NOT NULL,
    picture_url VARCHAR(1024),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE categories (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    parent_id UUID REFERENCES categories(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    color VARCHAR(20),
    icon VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_categories_root ON categories (user_id, lower(name)) WHERE parent_id IS NULL;
CREATE UNIQUE INDEX uq_categories_child ON categories (user_id, parent_id, lower(name)) WHERE parent_id IS NOT NULL;
CREATE INDEX idx_categories_user_parent ON categories (user_id, parent_id);

CREATE TABLE documents (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    category_id UUID NOT NULL REFERENCES categories(id) ON DELETE RESTRICT,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(1000),
    original_filename VARCHAR(255) NOT NULL,
    storage_key VARCHAR(512) NOT NULL UNIQUE,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_documents_user_category ON documents (user_id, category_id);
CREATE INDEX idx_documents_user_uploaded ON documents (user_id, uploaded_at DESC);

CREATE TABLE appointments (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    location VARCHAR(255),
    description VARCHAR(2000),
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    reminder_minutes INTEGER NOT NULL DEFAULT 60,
    reminder_sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_appointment_dates CHECK (end_at > start_at),
    CONSTRAINT chk_reminder_minutes CHECK (reminder_minutes >= 0)
);
CREATE INDEX idx_appointments_user_start ON appointments (user_id, start_at);
CREATE INDEX idx_appointments_reminder ON appointments (reminder_sent_at, start_at);

CREATE TABLE appointment_documents (
    appointment_id UUID NOT NULL REFERENCES appointments(id) ON DELETE CASCADE,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    PRIMARY KEY (appointment_id, document_id)
);

CREATE TABLE checklist_items (
    id UUID PRIMARY KEY,
    appointment_id UUID NOT NULL REFERENCES appointments(id) ON DELETE CASCADE,
    document_id UUID REFERENCES documents(id) ON DELETE SET NULL,
    label VARCHAR(300) NOT NULL,
    done BOOLEAN NOT NULL DEFAULT false,
    sort_order INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_checklist_appointment ON checklist_items (appointment_id, sort_order);
