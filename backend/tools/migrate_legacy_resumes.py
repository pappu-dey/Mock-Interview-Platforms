"""Audit or migrate legacy resume delivery types in the configured Cloudinary account."""
import argparse
import os
import re
from urllib.parse import unquote, urlsplit
from urllib.request import urlopen

import cloudinary
import cloudinary.api
import cloudinary.exceptions
import cloudinary.uploader
import cloudinary.utils
import mysql.connector


def identify(url, cloud_name):
    parts = urlsplit(url)
    match = re.fullmatch(r"/([^/]+)/(image|raw)/(upload|private|authenticated)/v[0-9]+/(resumes/.+)", parts.path)
    if (parts.scheme != "https" or parts.netloc != "res.cloudinary.com" or parts.query
            or not match or match[1] != cloud_name):
        raise ValueError("Unsupported Cloudinary URL")
    resource_type, delivery, public_id = match[2], match[3], unquote(match[4])
    if not re.fullmatch(r"resumes/[a-zA-Z0-9_.-]+(?:/[a-zA-Z0-9_.-]+)*", public_id):
        raise ValueError("Unsupported asset identifier")
    if any(segment in {".", ".."} for segment in public_id.split("/")):
        raise ValueError("Unsupported asset identifier")
    if resource_type == "image":
        if not public_id.endswith(".pdf"):
            raise ValueError("Unsupported image format")
        public_id = public_id[:-4]
    return resource_type, delivery, public_id


def get_asset(resource_type, delivery, public_id):
    try:
        return cloudinary.api.resource(public_id, resource_type=resource_type, type=delivery)
    except cloudinary.exceptions.NotFound:
        return None


def protect(resource_type, delivery, public_id):
    old = get_asset(resource_type, delivery, public_id)
    protected = get_asset(resource_type, "authenticated", public_id)
    if old and delivery != "authenticated":
        if protected:
            raise ValueError("Conflicting authenticated asset")
        cloudinary.uploader.rename(public_id, public_id, resource_type=resource_type,
                                   type=delivery, to_type="authenticated", invalidate=True,
                                   overwrite=False)
        protected = get_asset(resource_type, "authenticated", public_id)
        if not protected or protected["asset_id"] != old["asset_id"]:
            raise ValueError("Authenticated asset identity check failed")
    if not protected:
        raise ValueError("Cloudinary asset could not be located")

    options = {"resource_type": resource_type, "type": "authenticated", "secure": True, "sign_url": True}
    if resource_type == "image":
        options["format"] = "pdf"
    signed_url, _ = cloudinary.utils.cloudinary_url(public_id, **options)
    with urlopen(signed_url, timeout=15) as response:
        if not response.read(1):
            raise ValueError("Authenticated asset is empty")
    return protected["secure_url"]


def migrate(db, args, cloud_name):
    cursor = db.cursor()
    sql = "SELECT resume_id, resume_url FROM resumes WHERE storage_public_id IS NULL"
    params = ()
    if args.resume_id is not None:
        sql += " AND resume_id = %s"
        params = (args.resume_id,)
    cursor.execute(sql + " ORDER BY resume_id", params)
    failed = 0
    for resume_id, old_url in cursor.fetchall():
        try:
            resource_type, delivery, public_id = identify(old_url, cloud_name)
            if not args.apply:
                print(f"Resume {resume_id}: {resource_type}/{delivery}, eligible")
                continue
            new_url = protect(resource_type, delivery, public_id)
            cursor.execute(
                """UPDATE resumes SET storage_public_id = %s, resume_url = %s
                   WHERE resume_id = %s AND storage_public_id IS NULL AND resume_url = %s""",
                (public_id, new_url, resume_id, old_url),
            )
            if cursor.rowcount != 1:
                raise ValueError("Resume row changed during migration")
            db.commit()
            print(f"Resume {resume_id}: authenticated delivery verified")
        except (ValueError, cloudinary.exceptions.Error, mysql.connector.Error, OSError) as error:
            db.rollback()
            print(f"Resume {resume_id}: needs review ({type(error).__name__})")
            failed += 1
    return int(failed != 0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--resume-id", type=int, help="Audit or migrate one resume")
    parser.add_argument("--apply", action="store_true", help="Change delivery and invalidate the previous CDN URL")
    args = parser.parse_args()
    config = cloudinary.config()
    if not config.cloud_name or not config.api_key or not config.api_secret:
        parser.error("Set CLOUDINARY_URL for the target account")
    host = os.environ.get("ATS_MYSQL_HOST")
    ssl_ca = os.environ.get("ATS_MYSQL_SSL_CA")
    if host not in {"localhost", "127.0.0.1", "::1"} and not ssl_ca:
        parser.error("Set ATS_MYSQL_SSL_CA to the trusted CA for a remote database")
    try:
        with mysql.connector.connect(
            host=host,
            port=int(os.environ.get("ATS_MYSQL_PORT", "3306")),
            user=os.environ["ATS_MYSQL_USER"],
            password=os.environ.get("ATS_MYSQL_PASSWORD", ""),
            database=os.environ["ATS_MYSQL_DATABASE"],
            ssl_ca=ssl_ca,
            ssl_verify_cert=bool(ssl_ca),
            ssl_verify_identity=bool(ssl_ca),
            connection_timeout=10,
        ) as db:
            if not args.apply:
                db.start_transaction(readonly=True)
            return migrate(db, args, config.cloud_name)
    except (KeyError, mysql.connector.Error):
        parser.exit(1, "Could not connect to the configured MySQL database. Check ATS_MYSQL_* settings.\n")


if __name__ == "__main__":
    raise SystemExit(main())

