/*
  Wreighphrydgeyrreightyr - database setup script (schema only, no data).

  Run it ONCE in SQL Server Management Studio on a server where the database does not exist yet.
  It does not depend on a SQL Server version or on a file path: the database files are placed in your
  server's default data folder.

  BEFORE RUNNING:
    1. Change the password in the CREATE LOGIN line below.
    2. The server must allow "SQL Server and Windows Authentication mode" (SSMS > server Properties > Security).
    3. Put the same login name and password in Config.java (DB_USER and DB_PASS).
*/

USE [master]
GO

-- Database: created in the server's default data folder (no hard-coded file paths)
CREATE DATABASE [Wreighphrydgeyrreightyr]
GO

-- Login used by the web application (skipped if it already exists)
IF NOT EXISTS (SELECT 1 FROM sys.server_principals WHERE name = N'Wreighphrydgeyrreightyr')
    CREATE LOGIN [Wreighphrydgeyrreightyr]
        WITH PASSWORD = N'CHANGE_THIS_PASSWORD', CHECK_POLICY = OFF, DEFAULT_DATABASE = [Wreighphrydgeyrreightyr]
GO

USE [Wreighphrydgeyrreightyr]
GO

-- Database user for that login
IF NOT EXISTS (SELECT 1 FROM sys.database_principals WHERE name = N'Wreighphrydgeyrreightyr')
    CREATE USER [Wreighphrydgeyrreightyr] FOR LOGIN [Wreighphrydgeyrreightyr] WITH DEFAULT_SCHEMA = [dbo]
GO
ALTER ROLE [db_owner] ADD MEMBER [Wreighphrydgeyrreightyr]
GO

/****** Object:  Table [dbo].[alerts]******/
SET ANSI_NULLS ON
GO
SET QUOTED_IDENTIFIER ON
GO
CREATE TABLE [dbo].[alerts](
	[alert_id] [int] IDENTITY(1,1) NOT NULL,
	[alert_type] [nvarchar](20) NOT NULL,
	[message] [nvarchar](255) NOT NULL,
	[created_at] [datetime2](0) NOT NULL,
	[is_read] [bit] NOT NULL,
	[alert_key] [nvarchar](100) NULL,
	[user_id] [int] NULL,
	[device_pk] [int] NULL,
 CONSTRAINT [PK_alerts] PRIMARY KEY CLUSTERED 
(
	[alert_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
) ON [PRIMARY]
GO
/****** Object:  Table [dbo].[devices]******/
SET ANSI_NULLS ON
GO
SET QUOTED_IDENTIFIER ON
GO
CREATE TABLE [dbo].[devices](
	[device_pk] [int] IDENTITY(1,1) NOT NULL,
	[product_key] [nvarchar](40) NOT NULL,
	[user_id] [int] NULL,
	[device_name] [nvarchar](60) NULL,
	[claimed_at] [datetime2](0) NULL,
	[last_seen_at] [datetime2](0) NULL,
 CONSTRAINT [PK_devices] PRIMARY KEY CLUSTERED 
(
	[device_pk] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY],
 CONSTRAINT [UQ_devices_key] UNIQUE NONCLUSTERED 
(
	[product_key] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
) ON [PRIMARY]
GO
/****** Object:  Table [dbo].[inventory_batches]******/
SET ANSI_NULLS ON
GO
SET QUOTED_IDENTIFIER ON
GO
CREATE TABLE [dbo].[inventory_batches](
	[batch_id] [int] IDENTITY(1,1) NOT NULL,
	[product_id] [int] NOT NULL,
	[quantity] [int] NOT NULL,
	[unit] [nvarchar](30) NOT NULL,
	[expiration_date] [date] NOT NULL,
	[added_at] [datetime2](0) NOT NULL,
	[user_id] [int] NULL,
	[device_pk] [int] NULL,
 CONSTRAINT [PK_inventory_batches] PRIMARY KEY CLUSTERED 
(
	[batch_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
) ON [PRIMARY]
GO
/****** Object:  Table [dbo].[products]******/
SET ANSI_NULLS ON
GO
SET QUOTED_IDENTIFIER ON
GO
CREATE TABLE [dbo].[products](
	[product_id] [int] IDENTITY(1,1) NOT NULL,
	[barcode] [nvarchar](50) NOT NULL,
	[product_name] [nvarchar](150) NOT NULL,
	[brand] [nvarchar](100) NULL,
	[category] [nvarchar](60) NULL,
	[user_id] [int] NULL,
 CONSTRAINT [PK_products] PRIMARY KEY CLUSTERED 
(
	[product_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
) ON [PRIMARY]
GO
/****** Object:  Table [dbo].[sensor_readings]******/
SET ANSI_NULLS ON
GO
SET QUOTED_IDENTIFIER ON
GO
CREATE TABLE [dbo].[sensor_readings](
	[reading_id] [bigint] IDENTITY(1,1) NOT NULL,
	[device_id] [nvarchar](50) NOT NULL,
	[temperature] [decimal](5, 2) NULL,
	[door_open] [bit] NOT NULL,
	[recorded_at] [datetime2](0) NOT NULL,
	[user_id] [int] NULL,
	[device_pk] [int] NULL,
 CONSTRAINT [PK_sensor_readings] PRIMARY KEY CLUSTERED 
(
	[reading_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
) ON [PRIMARY]
GO
/****** Object:  Table [dbo].[users]******/
SET ANSI_NULLS ON
GO
SET QUOTED_IDENTIFIER ON
GO
CREATE TABLE [dbo].[users](
	[user_id] [int] IDENTITY(1,1) NOT NULL,
	[email] [nvarchar](254) NOT NULL,
	[password_hash] [nvarchar](200) NOT NULL,
	[email_verified] [bit] NOT NULL,
	[verify_hash] [char](64) NULL,
	[verify_expires] [datetime2](0) NULL,
	[verify_attempts] [int] NOT NULL,
	[verify_sent_at] [datetime2](0) NULL,
	[pending_key] [nvarchar](40) NULL,
	[failed_logins] [int] NOT NULL,
	[locked_until] [datetime2](0) NULL,
	[created_at] [datetime2](0) NOT NULL,
	[reset_hash] [char](64) NULL,
	[reset_expires] [datetime2](0) NULL,
	[reset_attempts] [int] NOT NULL,
	[reset_sent_at] [datetime2](0) NULL,
 CONSTRAINT [PK_users] PRIMARY KEY CLUSTERED 
(
	[user_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY],
 CONSTRAINT [UQ_users_email] UNIQUE NONCLUSTERED 
(
	[email] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, IGNORE_DUP_KEY = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
) ON [PRIMARY]
GO
/****** Object:  Index [idx_alert_device]******/
CREATE NONCLUSTERED INDEX [idx_alert_device] ON [dbo].[alerts]
(
	[user_id] ASC,
	[device_pk] ASC,
	[alert_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_alert_time]******/
CREATE NONCLUSTERED INDEX [idx_alert_time] ON [dbo].[alerts]
(
	[created_at] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_alert_user]******/
CREATE NONCLUSTERED INDEX [idx_alert_user] ON [dbo].[alerts]
(
	[user_id] ASC,
	[alert_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
SET ANSI_PADDING ON
GO
/****** Object:  Index [UX_alerts_key]******/
CREATE UNIQUE NONCLUSTERED INDEX [UX_alerts_key] ON [dbo].[alerts]
(
	[alert_key] ASC
)
WHERE ([alert_key] IS NOT NULL)
WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, IGNORE_DUP_KEY = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_batch_device]******/
CREATE NONCLUSTERED INDEX [idx_batch_device] ON [dbo].[inventory_batches]
(
	[user_id] ASC,
	[device_pk] ASC,
	[expiration_date] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_batch_expiry]******/
CREATE NONCLUSTERED INDEX [idx_batch_expiry] ON [dbo].[inventory_batches]
(
	[expiration_date] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_batch_user]******/
CREATE NONCLUSTERED INDEX [idx_batch_user] ON [dbo].[inventory_batches]
(
	[user_id] ASC,
	[expiration_date] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
SET ANSI_PADDING ON
GO
/****** Object:  Index [UX_products_user_barcode]******/
CREATE UNIQUE NONCLUSTERED INDEX [UX_products_user_barcode] ON [dbo].[products]
(
	[user_id] ASC,
	[barcode] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, IGNORE_DUP_KEY = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_reading_device]******/
CREATE NONCLUSTERED INDEX [idx_reading_device] ON [dbo].[sensor_readings]
(
	[user_id] ASC,
	[device_pk] ASC,
	[reading_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_reading_time]******/
CREATE NONCLUSTERED INDEX [idx_reading_time] ON [dbo].[sensor_readings]
(
	[recorded_at] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
/****** Object:  Index [idx_reading_user]******/
CREATE NONCLUSTERED INDEX [idx_reading_user] ON [dbo].[sensor_readings]
(
	[user_id] ASC,
	[reading_id] ASC
)WITH (PAD_INDEX = OFF, STATISTICS_NORECOMPUTE = OFF, SORT_IN_TEMPDB = OFF, DROP_EXISTING = OFF, ONLINE = OFF, ALLOW_ROW_LOCKS = ON, ALLOW_PAGE_LOCKS = ON) ON [PRIMARY]
GO
ALTER TABLE [dbo].[alerts] ADD  CONSTRAINT [DF_alert_time]  DEFAULT (sysdatetime()) FOR [created_at]
GO
ALTER TABLE [dbo].[alerts] ADD  CONSTRAINT [DF_alert_read]  DEFAULT ((0)) FOR [is_read]
GO
ALTER TABLE [dbo].[inventory_batches] ADD  CONSTRAINT [DF_batch_qty]  DEFAULT ((0)) FOR [quantity]
GO
ALTER TABLE [dbo].[inventory_batches] ADD  CONSTRAINT [DF_batch_unit]  DEFAULT (N'piece') FOR [unit]
GO
ALTER TABLE [dbo].[inventory_batches] ADD  CONSTRAINT [DF_batch_added]  DEFAULT (sysdatetime()) FOR [added_at]
GO
ALTER TABLE [dbo].[sensor_readings] ADD  CONSTRAINT [DF_reading_time]  DEFAULT (sysdatetime()) FOR [recorded_at]
GO
ALTER TABLE [dbo].[users] ADD  CONSTRAINT [DF_users_verified]  DEFAULT ((0)) FOR [email_verified]
GO
ALTER TABLE [dbo].[users] ADD  CONSTRAINT [DF_users_vattempts]  DEFAULT ((0)) FOR [verify_attempts]
GO
ALTER TABLE [dbo].[users] ADD  CONSTRAINT [DF_users_failed]  DEFAULT ((0)) FOR [failed_logins]
GO
ALTER TABLE [dbo].[users] ADD  CONSTRAINT [DF_users_created]  DEFAULT (sysdatetime()) FOR [created_at]
GO
ALTER TABLE [dbo].[users] ADD  CONSTRAINT [DF_users_rattempts]  DEFAULT ((0)) FOR [reset_attempts]
GO
ALTER TABLE [dbo].[alerts]  WITH CHECK ADD  CONSTRAINT [fk_alerts_device] FOREIGN KEY([device_pk])
REFERENCES [dbo].[devices] ([device_pk])
GO
ALTER TABLE [dbo].[alerts] CHECK CONSTRAINT [fk_alerts_device]
GO
ALTER TABLE [dbo].[alerts]  WITH CHECK ADD  CONSTRAINT [fk_alerts_user] FOREIGN KEY([user_id])
REFERENCES [dbo].[users] ([user_id])
GO
ALTER TABLE [dbo].[alerts] CHECK CONSTRAINT [fk_alerts_user]
GO
ALTER TABLE [dbo].[devices]  WITH CHECK ADD  CONSTRAINT [fk_devices_user] FOREIGN KEY([user_id])
REFERENCES [dbo].[users] ([user_id])
GO
ALTER TABLE [dbo].[devices] CHECK CONSTRAINT [fk_devices_user]
GO
ALTER TABLE [dbo].[inventory_batches]  WITH CHECK ADD  CONSTRAINT [fk_batch_product] FOREIGN KEY([product_id])
REFERENCES [dbo].[products] ([product_id])
GO
ALTER TABLE [dbo].[inventory_batches] CHECK CONSTRAINT [fk_batch_product]
GO
ALTER TABLE [dbo].[inventory_batches]  WITH CHECK ADD  CONSTRAINT [fk_batches_device] FOREIGN KEY([device_pk])
REFERENCES [dbo].[devices] ([device_pk])
GO
ALTER TABLE [dbo].[inventory_batches] CHECK CONSTRAINT [fk_batches_device]
GO
ALTER TABLE [dbo].[inventory_batches]  WITH CHECK ADD  CONSTRAINT [fk_batches_user] FOREIGN KEY([user_id])
REFERENCES [dbo].[users] ([user_id])
GO
ALTER TABLE [dbo].[inventory_batches] CHECK CONSTRAINT [fk_batches_user]
GO
ALTER TABLE [dbo].[products]  WITH CHECK ADD  CONSTRAINT [fk_products_user] FOREIGN KEY([user_id])
REFERENCES [dbo].[users] ([user_id])
GO
ALTER TABLE [dbo].[products] CHECK CONSTRAINT [fk_products_user]
GO
ALTER TABLE [dbo].[sensor_readings]  WITH CHECK ADD  CONSTRAINT [fk_readings_device] FOREIGN KEY([device_pk])
REFERENCES [dbo].[devices] ([device_pk])
GO
ALTER TABLE [dbo].[sensor_readings] CHECK CONSTRAINT [fk_readings_device]
GO
ALTER TABLE [dbo].[sensor_readings]  WITH CHECK ADD  CONSTRAINT [fk_readings_user] FOREIGN KEY([user_id])
REFERENCES [dbo].[users] ([user_id])
GO
ALTER TABLE [dbo].[sensor_readings] CHECK CONSTRAINT [fk_readings_user]
GO
ALTER TABLE [dbo].[inventory_batches]  WITH CHECK ADD  CONSTRAINT [chk_batch_qty] CHECK  (([quantity]>=(0)))
GO
ALTER TABLE [dbo].[inventory_batches] CHECK CONSTRAINT [chk_batch_qty]
GO
