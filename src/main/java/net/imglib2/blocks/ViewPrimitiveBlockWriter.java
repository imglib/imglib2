/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import java.util.function.Supplier;

import net.imglib2.Interval;
import net.imglib2.img.basictypeaccess.nio.BufferAccess;
import net.imglib2.transform.integer.MixedTransform;
import net.imglib2.type.NativeType;
import net.imglib2.type.PrimitiveType;
import net.imglib2.util.CloseableThreadLocal;
import net.imglib2.util.Intervals;

import static net.imglib2.blocks.PrimitiveBlocksUtils.invPermutationInversion;

class ViewPrimitiveBlockWriter< T extends NativeType< T >, R extends NativeType< R > > implements PrimitiveBlockWriter< T >
{
	private final ViewProperties< T, R > props;

	// writes into view root. root type primitive equivalent
	private final RangeWriter writer;

	// root primitive type
	private final TempArray< R > tempArrayPermute;

	// inverse of props.getPermuteInvertTransform(): from view block to root block
	private final PermuteInvert permuteInvert;

	// size of the root block, with the dimensions that are sliced away removed
	private final int[] permutedSize;

	private Supplier< PrimitiveBlockWriter< T > > threadSafeSupplier;

	public ViewPrimitiveBlockWriter( final ViewProperties< T, R > props )
	{
		if ( props.getExtension() != null )
			throw new IllegalArgumentException( "Out-of-bounds extensions are not supported" );
		if ( props.hasConverterSupplier() )
			throw new IllegalArgumentException( "Converters are not supported" );

		this.props = props;
		final PrimitiveType primitiveType = props.getRootType().getNativeTypeFactory().getPrimitiveType();
		final MemCopy memCopy = MemCopy.forPrimitiveType( primitiveType, false, props.getRoot().getAccessType() instanceof BufferAccess );
		// PermuteInvert copies between primitive arrays (from the src block
		// into a TempArray), never into a Buffer.
		final MemCopy permuteCopy = MemCopy.forPrimitiveType( primitiveType, false, false );
		writer = RangeWriter.create( props.getRoot(), memCopy );
		tempArrayPermute = TempArray.forPrimitiveType( primitiveType );
		permuteInvert = new PermuteInvert( permuteCopy, invPermutationInversion( props.getPermuteInvertTransform() ) );
		permutedSize = new int[ props.getViewNumDimensions() ];
	}

	@Override
	public T getType()
	{
		return props.getViewType();
	}

	@Override
	public int numDimensions()
	{
		return props.getViewNumDimensions();
	}

	private BlockInterval getTransformedInterval( final BlockInterval interval )
	{
		if ( !props.hasTransform() )
			return interval;

		final long[] srcPos = interval.min();
		final int[] srcSize = interval.size();
		final MixedTransform transform = props.getTransform();
		final int n = transform.numTargetDimensions();
		final BlockInterval destInterval = new BlockInterval( n );
		final long[] destPos = destInterval.min();
		final int[] destSize = destInterval.size();
		for ( int d = 0; d < n; d++ )
		{
			final int t = ( int ) transform.getTranslation( d );
			if ( transform.getComponentZero( d ) )
			{
				destPos[ d ] = t;
				destSize[ d ] = 1;
			}
			else
			{
				final int c = transform.getComponentMapping( d );
				destPos[ d ] = transform.getComponentInversion( d )
						? t - srcPos[ c ] - srcSize[ c ] + 1
						: t + srcPos[ c ];
				destSize[ d ] = srcSize[ c ];
			}
		}
		return destInterval;
	}

	/**
	 * Get the target size for {@link #permuteInvert}. This is the size of the
	 * root block {@code destSize}, with the dimensions that are sliced away
	 * removed. (These have size 1, so the flattened layout of the root block is
	 * the same.)
	 */
	private int[] getPermutedSize( final int[] destSize )
	{
		final MixedTransform transform = props.getTransform();
		final int n = transform.numTargetDimensions();
		int j = 0;
		for ( int d = 0; d < n; d++ )
			if ( !transform.getComponentZero( d ) )
				permutedSize[ j++ ] = destSize[ d ];
		return permutedSize;
	}

	/**
	 * Copy a block from primitive arrays (of the appropriate type) into the
	 * ({@code T}-typed) target.
	 *
	 * @param interval
	 * 		position and size of the block to write
	 * @param src
	 * 		primitive array to copy from. Must correspond to {@code T}, for
	 *      example, if {@code T} is {@code UnsignedByteType} then {@code src} must
	 *      be {@code byte[]}.
	 */
	@Override
	public void write( final Interval interval, final Object src )
	{
		final BlockInterval blockInterval = BlockInterval.asBlockInterval( interval );
		final int[] size = blockInterval.size();
		final int length = ( int ) Intervals.numElements( size );

		final BlockInterval destInterval = getTransformedInterval( blockInterval );
		final long[] destPos = destInterval.min();
		final int[] destSize = destInterval.size();

		final boolean doPermute = props.hasPermuteInvertTransform();
		if ( doPermute )
		{
			final Object writeSrc = tempArrayPermute.get( length );
			permuteInvert.permuteAndInvert( src, writeSrc, getPermutedSize( destSize ) );
			writer.write( destPos, writeSrc, destSize );
		}
		else
		{
			writer.write( destPos, src, destSize );
		}
	}

	@Override
	public PrimitiveBlockWriter< T > threadSafe()
	{
		if ( threadSafeSupplier == null )
			threadSafeSupplier = CloseableThreadLocal.withInitial( this::independentCopy )::get;
		return new PrimitiveBlockWriter< T >()
		{
			@Override
			public T getType()
			{
				return props.getViewType();
			}

			@Override
			public int numDimensions()
			{
				return props.getViewNumDimensions();
			}

			@Override
			public void write( final Interval interval, final Object src )
			{
				threadSafeSupplier.get().write( interval, src );
			}

			@Override
			public PrimitiveBlockWriter< T > independentCopy()
			{
				return ViewPrimitiveBlockWriter.this.independentCopy().threadSafe();
			}

			@Override
			public PrimitiveBlockWriter< T > threadSafe()
			{
				return this;
			}
		};
	}

	@Override
	public PrimitiveBlockWriter< T > independentCopy()
	{
		return new ViewPrimitiveBlockWriter<>( this );
	}

	private ViewPrimitiveBlockWriter( final ViewPrimitiveBlockWriter< T, R > blocks )
	{
		props = blocks.props;
		writer = blocks.writer.newInstance();
		permuteInvert = blocks.permuteInvert.newInstance();
		tempArrayPermute = blocks.tempArrayPermute.newInstance();
		permutedSize = new int[ blocks.permutedSize.length ];
	}
}
