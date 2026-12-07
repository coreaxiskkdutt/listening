/*
 * This file is auto-generated.  DO NOT MODIFY.
 */
package com.kitsumed.shizucallrecorder.aidl;
/** Binder contract implemented by the privileged (UID 2000 shell) user service. */
public interface IRecorderService extends android.os.IInterface
{
  /** Default implementation for IRecorderService. */
  public static class Default implements com.kitsumed.shizucallrecorder.aidl.IRecorderService
  {
    /** Reserved by Shizuku. Must be the first method and must exit the process. */
    @Override public void destroy() throws android.os.RemoteException
    {
    }
    /** Silently grants runtime permissions and battery exemption for this package. */
    @Override public int initialize(java.lang.String packageName) throws android.os.RemoteException
    {
      return 0;
    }
    /** Starts uplink + downlink capture into the app-owned MPEG-4/AAC descriptor. */
    @Override public boolean startRecording(android.os.ParcelFileDescriptor output, int bitRate, int sampleRate) throws android.os.RemoteException
    {
      return false;
    }
    /** Stops capture and finalises the file. */
    @Override public void stopRecording() throws android.os.RemoteException
    {
    }
    @Override public boolean isRecording() throws android.os.RemoteException
    {
      return false;
    }
    @Override
    public android.os.IBinder asBinder() {
      return null;
    }
  }
  /** Local-side IPC implementation stub class. */
  public static abstract class Stub extends android.os.Binder implements com.kitsumed.shizucallrecorder.aidl.IRecorderService
  {
    /** Construct the stub at attach it to the interface. */
    public Stub()
    {
      this.attachInterface(this, DESCRIPTOR);
    }
    /**
     * Cast an IBinder object into an com.kitsumed.shizucallrecorder.aidl.IRecorderService interface,
     * generating a proxy if needed.
     */
    public static com.kitsumed.shizucallrecorder.aidl.IRecorderService asInterface(android.os.IBinder obj)
    {
      if ((obj==null)) {
        return null;
      }
      android.os.IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
      if (((iin!=null)&&(iin instanceof com.kitsumed.shizucallrecorder.aidl.IRecorderService))) {
        return ((com.kitsumed.shizucallrecorder.aidl.IRecorderService)iin);
      }
      return new com.kitsumed.shizucallrecorder.aidl.IRecorderService.Stub.Proxy(obj);
    }
    @Override public android.os.IBinder asBinder()
    {
      return this;
    }
    @Override public boolean onTransact(int code, android.os.Parcel data, android.os.Parcel reply, int flags) throws android.os.RemoteException
    {
      java.lang.String descriptor = DESCRIPTOR;
      if (code >= android.os.IBinder.FIRST_CALL_TRANSACTION && code <= android.os.IBinder.LAST_CALL_TRANSACTION) {
        data.enforceInterface(descriptor);
      }
      switch (code)
      {
        case INTERFACE_TRANSACTION:
        {
          reply.writeString(descriptor);
          return true;
        }
      }
      switch (code)
      {
        case TRANSACTION_destroy:
        {
          this.destroy();
          reply.writeNoException();
          break;
        }
        case TRANSACTION_initialize:
        {
          java.lang.String _arg0;
          _arg0 = data.readString();
          int _result = this.initialize(_arg0);
          reply.writeNoException();
          reply.writeInt(_result);
          break;
        }
        case TRANSACTION_startRecording:
        {
          android.os.ParcelFileDescriptor _arg0;
          _arg0 = _Parcel.readTypedObject(data, android.os.ParcelFileDescriptor.CREATOR);
          int _arg1;
          _arg1 = data.readInt();
          int _arg2;
          _arg2 = data.readInt();
          boolean _result = this.startRecording(_arg0, _arg1, _arg2);
          reply.writeNoException();
          reply.writeInt(((_result)?(1):(0)));
          break;
        }
        case TRANSACTION_stopRecording:
        {
          this.stopRecording();
          reply.writeNoException();
          break;
        }
        case TRANSACTION_isRecording:
        {
          boolean _result = this.isRecording();
          reply.writeNoException();
          reply.writeInt(((_result)?(1):(0)));
          break;
        }
        default:
        {
          return super.onTransact(code, data, reply, flags);
        }
      }
      return true;
    }
    private static class Proxy implements com.kitsumed.shizucallrecorder.aidl.IRecorderService
    {
      private android.os.IBinder mRemote;
      Proxy(android.os.IBinder remote)
      {
        mRemote = remote;
      }
      @Override public android.os.IBinder asBinder()
      {
        return mRemote;
      }
      public java.lang.String getInterfaceDescriptor()
      {
        return DESCRIPTOR;
      }
      /** Reserved by Shizuku. Must be the first method and must exit the process. */
      @Override public void destroy() throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          boolean _status = mRemote.transact(Stub.TRANSACTION_destroy, _data, _reply, 0);
          _reply.readException();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
      }
      /** Silently grants runtime permissions and battery exemption for this package. */
      @Override public int initialize(java.lang.String packageName) throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        int _result;
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          _data.writeString(packageName);
          boolean _status = mRemote.transact(Stub.TRANSACTION_initialize, _data, _reply, 0);
          _reply.readException();
          _result = _reply.readInt();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
        return _result;
      }
      /** Starts uplink + downlink capture into the app-owned MPEG-4/AAC descriptor. */
      @Override public boolean startRecording(android.os.ParcelFileDescriptor output, int bitRate, int sampleRate) throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        boolean _result;
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          _Parcel.writeTypedObject(_data, output, 0);
          _data.writeInt(bitRate);
          _data.writeInt(sampleRate);
          boolean _status = mRemote.transact(Stub.TRANSACTION_startRecording, _data, _reply, 0);
          _reply.readException();
          _result = (0!=_reply.readInt());
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
        return _result;
      }
      /** Stops capture and finalises the file. */
      @Override public void stopRecording() throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          boolean _status = mRemote.transact(Stub.TRANSACTION_stopRecording, _data, _reply, 0);
          _reply.readException();
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
      }
      @Override public boolean isRecording() throws android.os.RemoteException
      {
        android.os.Parcel _data = android.os.Parcel.obtain();
        android.os.Parcel _reply = android.os.Parcel.obtain();
        boolean _result;
        try {
          _data.writeInterfaceToken(DESCRIPTOR);
          boolean _status = mRemote.transact(Stub.TRANSACTION_isRecording, _data, _reply, 0);
          _reply.readException();
          _result = (0!=_reply.readInt());
        }
        finally {
          _reply.recycle();
          _data.recycle();
        }
        return _result;
      }
    }
    static final int TRANSACTION_destroy = (android.os.IBinder.FIRST_CALL_TRANSACTION + 16777114);
    static final int TRANSACTION_initialize = (android.os.IBinder.FIRST_CALL_TRANSACTION + 1);
    static final int TRANSACTION_startRecording = (android.os.IBinder.FIRST_CALL_TRANSACTION + 2);
    static final int TRANSACTION_stopRecording = (android.os.IBinder.FIRST_CALL_TRANSACTION + 3);
    static final int TRANSACTION_isRecording = (android.os.IBinder.FIRST_CALL_TRANSACTION + 4);
  }
  public static final java.lang.String DESCRIPTOR = "com.kitsumed.shizucallrecorder.aidl.IRecorderService";
  /** Reserved by Shizuku. Must be the first method and must exit the process. */
  public void destroy() throws android.os.RemoteException;
  /** Silently grants runtime permissions and battery exemption for this package. */
  public int initialize(java.lang.String packageName) throws android.os.RemoteException;
  /** Starts uplink + downlink capture into the app-owned MPEG-4/AAC descriptor. */
  public boolean startRecording(android.os.ParcelFileDescriptor output, int bitRate, int sampleRate) throws android.os.RemoteException;
  /** Stops capture and finalises the file. */
  public void stopRecording() throws android.os.RemoteException;
  public boolean isRecording() throws android.os.RemoteException;
  /** @hide */
  static class _Parcel {
    static private <T> T readTypedObject(
        android.os.Parcel parcel,
        android.os.Parcelable.Creator<T> c) {
      if (parcel.readInt() != 0) {
          return c.createFromParcel(parcel);
      } else {
          return null;
      }
    }
    static private <T extends android.os.Parcelable> void writeTypedObject(
        android.os.Parcel parcel, T value, int parcelableFlags) {
      if (value != null) {
        parcel.writeInt(1);
        value.writeToParcel(parcel, parcelableFlags);
      } else {
        parcel.writeInt(0);
      }
    }
  }
}
